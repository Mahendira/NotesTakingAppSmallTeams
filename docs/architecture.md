# System Architecture

## 1. Architectural Style: Layered Modular Monolith
The application is implemented as a **layered modular monolith** using Java 21 and Spring Boot 3.4:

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

### Package Structure (`com.smallteams.notes`)
- `auth/` — Registration, local login, JWT issuance/validation (`JwtService`, `JwtAuthenticationFilter`), Google OAuth2/OIDC user mapping (`GoogleOidcUserService`, `OAuth2AuthenticationSuccessHandler`).
- `user/` — `User` entity, `AuthProvider`, `UserRepository`, `UserService`, `GET /api/users/me`.
- `team/` — `Team` entity, `TeamRepository`, and `TeamService` (team grouping used for `TEAM`-visible note sharing).
- `note/` — `Note`, `NoteShare`, `NoteVisibility`, `SharePermission`, `NoteAccessLevel`, `NoteRepository`, `NoteShareRepository`, `NoteService`, `NoteController` (`/api/notes/**`), and DTOs.
- `summarization/` — `NoteSummarizationService` interface, `OpenAiNoteSummarizationService` (configurable HTTP adapter with timeouts/retries/input limits), `StubNoteSummarizationService` (deterministic stub).
- `config/` — `SecurityConfig`, `OpenApiConfig`, `JwtProperties`, `AiProperties`, `RestClientConfig`.
- `common/` — Standardized `ApiErrorResponse`, `GlobalExceptionHandler`, and domain exceptions.

### Why Modular Monolith over Microservices?
For small teams, microservices would add network latency, distributed transactions, service discovery, multiple CI/CD pipelines, and operational overhead with no scaling benefit. A modular monolith keeps strict package boundaries so any module (such as `summarization`) could be extracted later if workload warrants it, while preserving ACID transactions, simple local execution, and a single deployable container.

## 2. Data Model (Flyway `V1__init_schema.sql` & `V2__add_note_sharing.sql`)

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

- **`teams`**: `id (UUID PK)`, `name (VARCHAR)`, `normalized_name (VARCHAR UNIQUE)`, `created_at (TIMESTAMP)`.
- **`users`**: `id (UUID PK)`, `email (VARCHAR UNIQUE)`, `password_hash (VARCHAR nullable for OIDC)`, `display_name (VARCHAR)`, `auth_provider (VARCHAR: LOCAL|GOOGLE)`, `provider_issuer (VARCHAR)`, `provider_subject (VARCHAR)`, `email_verified (BOOLEAN)`, `team_id (UUID FK -> teams.id)`, `created_at`, `updated_at`. Unique index on `(provider_issuer, provider_subject)`.
- **`notes`**: `id (UUID PK)`, `title (VARCHAR(200))`, `content (TEXT)`, `owner_id (UUID FK -> users.id ON DELETE CASCADE)`, `visibility (VARCHAR(16) NOT NULL DEFAULT 'PRIVATE': PRIVATE|TEAM)`, `team_id (UUID FK -> teams.id ON DELETE SET NULL)`, `team_permission (VARCHAR(16): READ|EDIT)`, `created_at`, `updated_at`. Indexes on `(owner_id, updated_at DESC)` and `(team_id, visibility)`.
- **`note_shares`**: `id (UUID PK)`, `note_id (UUID FK -> notes.id ON DELETE CASCADE)`, `shared_with_user_id (UUID FK -> users.id ON DELETE CASCADE)`, `permission (VARCHAR(16) NOT NULL: READ|EDIT)`, `created_at`. Unique constraint on `(note_id, shared_with_user_id)` and index on `(shared_with_user_id, note_id)`.

## 3. Authentication and Authorization Design

### 3.1 Local Registration & JWT Flow
1. Client calls `POST /api/auth/register` or `POST /api/auth/login`.
2. `AuthService` hashes/verifies passwords via BCrypt and delegates token generation to `JwtService`.
3. `JwtService` signs a short-lived HMAC-SHA256 JWT containing `sub` (user UUID), `email`, `iss`, `aud`, `iat`, and `exp`.
4. `JwtAuthenticationFilter` extracts `Authorization: Bearer <token>`, validates signature, issuer, audience, and expiration, and populates `SecurityContextHolder` with `UserPrincipal(userId, email)`.
5. Invalid, malformed, or expired tokens are rejected with `401 Unauthorized`.

### 3.2 Google OAuth2 / OIDC Flow
1. User initiates browser login at `GET /oauth2/authorization/google`.
2. Google redirects back to `/login/oauth2/code/google` with an authorization code.
3. Spring Security exchanges the code for tokens and validates the Google ID token's signature (via Google JWKS), issuer (`https://accounts.google.com`), audience (`GOOGLE_CLIENT_ID`), and expiration.
4. `GoogleOidcUserService`:
   - Rejects any token where `email_verified` is not `true`.
   - Looks up the user by `(issuer, subject)`.
   - **Safe Account-Linking Policy:** If no `(issuer, subject)` match exists, checks whether a `LOCAL` account already owns that email. If so, login is **rejected** rather than silently merging accounts, preventing account-takeover vectors via unlinked external providers. Otherwise, provisions a new `GOOGLE` user.
5. `OAuth2AuthenticationSuccessHandler` mints a short-lived application JWT and returns JSON (or redirects to `APP_OAUTH2_SUCCESS_REDIRECT_URI` if configured) containing the Bearer token that can be pasted into Swagger UI's **Authorize** dialog.

#### Google Cloud Console Configuration
1. Create an OAuth 2.0 Client ID (**Web application**) in Google Cloud Console.
2. Add Authorized Redirect URIs:
   - Local: `http://localhost:8080/login/oauth2/code/google`
   - Production: `https://<your-digitalocean-domain>/login/oauth2/code/google`
3. Configure environment variables:
   - `GOOGLE_CLIENT_ID`
   - `GOOGLE_CLIENT_SECRET`
   - `APP_OAUTH2_SUCCESS_REDIRECT_URI` (optional; omit to receive the JWT JSON response directly in the browser for copying into Swagger UI).

#### Swagger Testing Note
- **Local Auth in Swagger:** Call `POST /api/auth/register` or `POST /api/auth/login`, copy `accessToken`, click **Authorize** in Swagger UI, and paste the token.
- **Google Auth in Swagger:** Open `GET /oauth2/authorization/google` in a browser tab (OAuth2 Authorization Code requires browser redirects), complete Google sign-in, copy the issued `accessToken` from the callback response, and paste it into Swagger UI's **Authorize** dialog.

### 3.3 Note Ownership, Sharing & IDOR Prevention
- Every note has a single `owner_id` derived exclusively from the authenticated JWT principal. Request DTOs (`CreateNoteRequest`, `UpdateNoteRequest`) do not declare `ownerId`.
- All notes default to `visibility = PRIVATE`, granting access only to the owner.
- `NoteService` resolves each caller's effective `NoteAccessLevel` (`OWNER`, `EDIT`, `READ`, or none) from:
  1. Ownership (`note.ownerId == callerId` -> `OWNER`).
  2. Team visibility (`note.visibility == TEAM && note.teamId == callerTeamId` -> `note.teamPermission`).
  3. Direct share (`note_shares` row for `(noteId, callerId)` -> `share.permission`).
  When both team visibility and a direct share apply, the higher permission (`EDIT` over `READ`) wins.
- **Status codes:**
  - Inaccessible or non-existent notes always return `404 Not Found` across all `/api/notes/{id}**` endpoints to prevent resource-existence disclosure (IDOR).
  - Callers with `READ` access who attempt to edit (`PUT /api/notes/{id}`) receive `403 Forbidden`.
  - Non-owner collaborators (`READ` or `EDIT`) who attempt owner-only actions (`DELETE /api/notes/{id}`, `PUT /api/notes/{id}/visibility`, `/api/notes/{id}/shares/**`) receive `403 Forbidden`.

```mermaid
flowchart TD
    A[API Request] --> B{Valid JWT?}
    B -- No --> U[401 Unauthorized]
    B -- Yes --> C{Note exists?}
    C -- No --> N[404 Not Found]
    C -- Yes --> O{Caller is owner?}
    O -- Yes --> OA[AccessLevel = OWNER: Allow all operations]
    O -- No --> R[Check TEAM visibility on caller team & direct note_shares row]
    R --> E{Effective permission}
    E -- None --> N
    E -- READ --> RO{Operation}
    E -- EDIT --> RW{Operation}
    RO -- Read / List / Summarize --> Allow[Allow]
    RO -- Edit / Delete / Visibility / Shares --> F[403 Forbidden]
    RW -- Read / List / Summarize / Edit --> Allow
    RW -- Delete / Visibility / Shares --> F
```

See [Note Sharing Architecture & Workflows](note-sharing-architecture.md) for detailed sequence diagrams (creation, team sharing, per-user sharing, revocation, and concurrent updates) and the proposed v2 security hardening roadmap.

## 4. OpenAI Summarization Architecture
- **Abstraction:** `NoteSummarizationService` decouples note management from any specific LLM vendor.
- **Authorization First:** `NoteService.summarizeNote(userId, noteId)` verifies read access (`OWNER`, `EDIT`, or `READ`) *before* invoking `NoteSummarizationService`.
- **Resilience Controls (`OpenAiNoteSummarizationService`):**
  - Placeholder detection: rejects blank or `YOUR_OPENAI_API_KEY_PLACEHOLDER` keys with `503 Service Unavailable`.
  - Input cap: truncates content beyond `app.ai.max-input-chars` (default 12,000 characters) and sets `truncated: true` in the response.
  - Timeouts: configurable connect timeout (`3s`) and read timeout (`15s`).
  - Bounded retries: retries transient network/5xx errors up to `app.ai.max-retries` (default `2`) with short backoff; does not retry 4xx client errors.
  - Rate limit handling: HTTP `429` maps to `AiRateLimitException` (`429 Too Many Requests`).
- **Token & Cost Implications:** With `max-input-chars=12000` (~3,000 tokens) and `max_tokens=200` on `gpt-4o-mini`, each request has a predictable, bounded upper cost. Enforcing max input size prevents runaway token bills from oversized notes.
- **Security & Privacy Implications:** Calling OpenAI transmits note title and content to a third-party processor outside the application's database boundary. Operators should:
  - Inform users before enabling live external summarization.
  - Use an OpenAI API tier with zero-data-retention / non-training terms for team data.
  - Never log note content, prompt bodies, or `OPENAI_API_KEY`.
  - Keep summarization opt-in per note (`POST /api/notes/{id}/summarize`) rather than automatically sending every saved note to an external API.
