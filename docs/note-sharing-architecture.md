# Note Sharing Architecture & Workflows

This document provides visual architecture, data-model, authorization, and sequence workflow diagrams for note visibility (`PRIVATE` / `TEAM`) and per-user sharing (`READ` / `EDIT`) in `NotesTakingAppSmallTeams`, along with the proposed v2 hardening roadmap.

## 1. Permission Matrix (Implemented)

Applies to a single note after JWT authentication (`JwtAuthenticationFilter`):

| Actor / Access | Read / List | Update Content | Summarize via AI | Delete | Change Visibility / Shares |
| :--- | :---: | :---: | :---: | :---: | :---: |
| **Owner** (`OWNER`, any visibility) | Yes | Yes | Yes* | Yes | Yes |
| **Teammate**, `PRIVATE` (no direct share) | No (`404`) | No (`404`) | No (`404`) | No (`404`) | No (`404`) |
| **Teammate**, `TEAM` (`READ`) | Yes | No (`403`) | Yes* | No (`403`) | No (`403`) |
| **Teammate**, `TEAM` (`EDIT`) | Yes | Yes | Yes* | No (`403`) | No (`403`) |
| **Direct recipient**, `note_shares` (`READ`) | Yes | No (`403`) | Yes* | No (`403`) | No (`403`) |
| **Direct recipient**, `note_shares` (`EDIT`) | Yes | Yes | Yes* | No (`403`) | No (`403`) |
| **Other team / unshared user** | No (`404`) | No (`404`) | No (`404`) | No (`404`) | No (`404`) |
| **Unauthenticated caller** | No (`401`) | No (`401`) | No (`401`) | No (`401`) | No (`401`) |

\* Subject to configured AI provider (`AI_PROVIDER=openai` with valid key, or `AI_PROVIDER=stub`). When both `TEAM` visibility and a direct `note_shares` row apply, the higher permission (`EDIT` over `READ`) wins.

## 2. System Architecture (Implemented)

```mermaid
flowchart TB
    Client[Swagger UI or API Client] --> Security[Spring Security - JWT & Google OIDC]
    Security --> AC[AuthController / UserController]
    Security --> NC[NoteController]
    subgraph App[Spring Boot Modular Monolith]
      AC --> AS[AuthService / GoogleOidcUserService / UserService]
      AS --> TS[TeamService]
      NC --> NS[NoteService]
      NS --> NR[NoteRepository]
      NS --> SR[NoteShareRepository]
      NS --> UR[UserRepository]
      AS --> UR
      TS --> TR[TeamRepository]
      NS --> AI[NoteSummarizationService]
    end
    NR --> DB[(PostgreSQL 16 / Local H2)]
    SR --> DB
    UR --> DB
    TR --> DB
    AI --> Stub[Offline Stub Provider]
    AI --> OpenAI[Optional OpenAI API]
```

## 3. Data Model (`V1__init_schema.sql` + `V2__add_note_sharing.sql`)

```mermaid
erDiagram
    TEAMS ||--o{ USERS : groups
    USERS ||--o{ NOTES : owns
    TEAMS o|--o{ NOTES : team_visibility
    NOTES ||--o{ NOTE_SHARES : grants
    USERS ||--o{ NOTE_SHARES : receives

    TEAMS {
      uuid id PK
      varchar name
      varchar normalized_name UK
      timestamp created_at
    }
    USERS {
      uuid id PK
      varchar email UK
      varchar password_hash
      varchar display_name
      varchar auth_provider
      varchar provider_issuer
      varchar provider_subject
      boolean email_verified
      uuid team_id FK
      timestamp created_at
      timestamp updated_at
    }
    NOTES {
      uuid id PK
      uuid owner_id FK
      varchar title
      text content
      varchar visibility
      uuid team_id FK
      varchar team_permission
      timestamp created_at
      timestamp updated_at
    }
    NOTE_SHARES {
      uuid id PK
      uuid note_id FK
      uuid shared_with_user_id FK
      varchar permission
      timestamp created_at
    }
```

## 4. Workflows

### 4.1 Create a Private Note (Default)

```mermaid
sequenceDiagram
    participant O as Owner
    participant API as NoteController
    participant S as NoteService
    participant DB as Database
    O->>API: POST /api/notes { title, content }
    API->>API: Validate JWT & DTO (ignore any client ownerId)
    API->>S: createNote(callerId, request)
    S->>DB: INSERT notes (owner_id=callerId, visibility='PRIVATE')
    DB-->>S: Saved Note
    S-->>API: NoteResponse (visibility=PRIVATE, accessLevel=OWNER)
    API-->>O: 201 Created
```

### 4.2 Explicitly Share with the Entire Team

```mermaid
sequenceDiagram
    participant O as Owner
    participant API as NoteController
    participant S as NoteService
    participant DB as Database
    O->>API: PUT /api/notes/{id}/visibility { visibility: TEAM, teamPermission: READ|EDIT }
    API->>S: updateVisibility(callerId, noteId, request)
    S->>DB: Verify caller is OWNER and load owner's teamId
    alt Owner has a team
        S->>DB: Column-scoped UPDATE notes SET visibility='TEAM', team_id=?, team_permission=?, updated_at=?
        DB-->>S: Updated row
        S-->>API: NoteResponse (visibility=TEAM, accessLevel=OWNER)
        API-->>O: 200 OK
    else Caller not owner / no access / no team
        S-->>API: 403 Forbidden / 404 Not Found / 400 Bad Request
        API-->>O: Error response
    end
```

### 4.3 Share with Specific Users (with Concurrent Upsert Recovery)

```mermaid
sequenceDiagram
    participant O as Owner
    participant API as NoteController
    participant S as NoteService
    participant DB as Database
    participant R as Recipient
    O->>API: POST /api/notes/{id}/shares { email or userId, permission: READ|EDIT }
    API->>S: shareWithUser(callerId, noteId, request)
    S->>DB: Verify OWNER, resolve recipient, reject self-share
    S->>DB: REQUIRES_NEW tx: find-or-insert note_shares (saveAndFlush)
    alt Unique constraint race (uq_note_shares_note_user)
        S->>DB: Fresh REQUIRES_NEW tx: load winning share, apply permission, saveAndFlush
    end
    DB-->>S: Persisted NoteShare
    S-->>API: NoteShareResponse
    API-->>O: 200 OK
    R->>API: GET /api/notes/{id}
    API->>DB: Resolve accessLevel from note + note_shares
    API-->>R: 200 OK (accessLevel=READ or EDIT)
```

### 4.4 Authorization Decision

```mermaid
flowchart TD
    A[API Request] --> B{Valid JWT?}
    B -- No --> U[401 Unauthorized]
    B -- Yes --> C{Note exists?}
    C -- No --> N[404 Not Found]
    C -- Yes --> O{Caller is owner?}
    O -- Yes --> OA[Allow owner operations]
    O -- No --> R[Evaluate TEAM visibility + note_shares]
    R --> E{Effective accessLevel}
    E -- None --> N
    E -- READ --> RO{Operation}
    E -- EDIT --> RW{Operation}
    RO -- Read / List / Summarize --> Allow[Allow]
    RO -- Edit / Delete / Visibility / Shares --> F[403 Forbidden]
    RW -- Read / List / Summarize / Edit --> Allow
    RW -- Delete / Visibility / Shares --> F
```

For `GET /api/notes?scope=all|owned|shared`, the equivalent visibility and `EXISTS (SELECT 1 FROM note_shares ...)` predicates are applied directly in SQL via `NoteRepository` so pagination and total counts never leak unauthorized notes.

### 4.5 Revoke a Per-User Share or Return to `PRIVATE`

```mermaid
sequenceDiagram
    participant O as Owner
    participant API as NoteController
    participant S as NoteService
    participant DB as Database
    participant R as Former Recipient
    alt Revoke specific user share
        O->>API: DELETE /api/notes/{id}/shares/{userId}
        API->>S: revokeShare(callerId, noteId, userId)
        S->>DB: Verify OWNER & DELETE FROM note_shares
        API-->>O: 204 No Content
    else Switch back to PRIVATE
        O->>API: PUT /api/notes/{id}/visibility { visibility: PRIVATE }
        API->>S: updateVisibility(callerId, noteId, PRIVATE)
        S->>DB: Column-scoped UPDATE notes SET visibility='PRIVATE', team_id=NULL, team_permission=NULL
        API-->>O: 200 OK
    end
    R->>API: GET /api/notes/{id}
    API->>DB: Re-evaluate current persisted access
    API-->>R: 404 Not Found (if no remaining access)
```

### 4.6 Concurrent Content Edits vs. Visibility Changes

```mermaid
sequenceDiagram
    participant C as Collaborator (EDIT)
    participant O as Owner
    participant API as NoteService
    participant DB as Database
    par Concurrent content update
        C->>API: PUT /api/notes/{id} { title, content }
        API->>DB: Verify EDIT access
        API->>DB: Column-scoped UPDATE notes SET title=?, content=?, updated_at=?
    and Concurrent visibility revocation
        O->>API: PUT /api/notes/{id}/visibility { visibility: PRIVATE }
        API->>DB: Verify OWNER access
        API->>DB: Column-scoped UPDATE notes SET visibility='PRIVATE', team_id=NULL, team_permission=NULL, updated_at=?
    end
    Note over API,DB: Disjoint column-scoped UPDATEs prevent an overlapping content edit from restoring revoked team visibility
```

## 5. Proposed v2 Security Hardening Roadmap

The following enhancements are planned as incremental follow-up PRs to further harden multi-team collaboration beyond v1:

- **Verified Team Membership & Invitations:** Replace self-service `teamName` assignment at registration with trusted team invitations (`POST /api/teams/{teamId}/invitations`, `POST /api/team-invitations/{id}/accept`, `DELETE /api/teams/{teamId}/members/{userId}`) and verified membership status.
- **Email Verification for Local Accounts:** Require verified email ownership before allowing email-based sharing to local accounts.
- **Optimistic Locking (`version` column):** Add `@Version` on `notes` and `expectedVersion` on `PUT /api/notes/{id}` to return `409 Conflict` on stale concurrent content edits.
- **Dedicated `SHARED` Visibility Mode & Atomic Mode Switching:** Optionally separate `PRIVATE`, `TEAM`, and `SHARED` modes so returning to `PRIVATE` also clears explicit `note_shares` rows atomically.
- **Access Audit Trail (`note_audit`):** Persist structured audit events (actor, note/team ID, action, timestamp — never note content or tokens) for visibility, share, and membership changes.
- **Owner-Only AI Policy Option:** Optionally restrict `POST /api/notes/{id}/summarize` to note owners only so collaborators cannot transmit another owner's note to an external AI provider.
