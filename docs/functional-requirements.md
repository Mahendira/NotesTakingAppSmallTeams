# Functional Requirements

## 1. Overview
The Notes Taking REST API enables members of small teams to create, organize, manage, and optionally summarize personal notes behind strong authentication and strict server-side ownership controls.

## 2. User Stories and Acceptance Criteria

### US-1: Local User Registration
**As a** new user, **I want to** register an account using my email and password (and optionally specify a team name), **so that** I can securely store private notes.

**Acceptance Criteria:**
- `POST /api/auth/register` accepts `email`, `password` (minimum 8 characters), `displayName`, and optional `teamName`.
- Passwords are stored exclusively as salted BCrypt hashes; plaintext passwords are never logged or persisted.
- Duplicate email registration returns `409 Conflict` with a standardized error payload.
- Successful registration returns `201 Created` with user metadata and a signed short-lived JWT access token.

### US-2: Local User Login
**As a** registered user, **I want to** log in with my email and password, **so that** I receive a JWT access token to call protected endpoints.

**Acceptance Criteria:**
- `POST /api/auth/login` verifies credentials via Spring Security and returns `200 OK` with a signed JWT access token and expiration metadata.
- Invalid credentials return `401 Unauthorized` without disclosing whether the email exists.

### US-3: Google OAuth2 / OIDC Login
**As a** user with a Google account, **I want to** sign in via Google OAuth2 Authorization Code flow, **so that** I do not have to manage a separate local password.

**Acceptance Criteria:**
- Spring Security validates the Google ID token signature, issuer (`https://accounts.google.com`), audience (client ID), and expiration.
- Unverified Google emails (`email_verified != true`) are rejected.
- Internal accounts are mapped by `(provider_issuer, provider_subject)`.
- Existing local accounts are **not** automatically merged by email address alone (safe account-linking policy).
- After browser callback authentication, the API issues a short-lived application JWT for calling `/api/**` endpoints.

### US-4: Current User Profile
**As an** authenticated user, **I want to** inspect my account profile via `GET /api/users/me`, **so that** I can verify my identity, auth provider, and team membership.

**Acceptance Criteria:**
- Returns `200 OK` with `id`, `email`, `displayName`, `authProvider`, `teamId`, `teamName`, and `createdAt`.
- Unauthenticated or expired-token requests return `401 Unauthorized`.

### US-5: Private Note CRUD
**As an** authenticated user, **I want to** create, list (paginated), view, update, and delete my own notes, **so that** I can manage my work notes.

**Acceptance Criteria:**
- `POST /api/notes` creates a note owned by the authenticated principal and returns `201 Created` with `id`, `title`, `content`, `ownerId`, `createdAt`, and `updatedAt`. Any client-supplied `ownerId` field is ignored.
- `GET /api/notes` returns `200 OK` with only the caller's notes, supporting `page`, `size`, and `sort` (default: `updatedAt,desc`).
- `GET /api/notes/{id}` returns `200 OK` for the owner and `404 Not Found` for missing notes or notes owned by another user.
- `PUT /api/notes/{id}` updates `title` and `content` for the owner (`200 OK`) and returns `404 Not Found` for non-owned or missing notes.
- `DELETE /api/notes/{id}` deletes the note for the owner (`204 No Content`) and returns `404 Not Found` for non-owned or missing notes.

### US-6: Optional AI Note Summarization
**As an** authenticated user, **I want to** generate an AI summary of my own note via `POST /api/notes/{id}/summarize`, **so that** I can quickly review long notes.

**Acceptance Criteria:**
- Server verifies note ownership before reading content for summarization; non-owned notes return `404 Not Found`.
- Summarization delegates to `NoteSummarizationService` (OpenAI-backed adapter with configurable placeholder credentials, plus a deterministic stub for local/test runs).
- Missing/placeholder API keys, upstream timeouts, or API errors return `503 Service Unavailable` (or `429 Too Many Requests` on rate limits) without mutating or corrupting note data.
- Basic note CRUD continues to work normally when AI summarization is unconfigured or unavailable.

### US-7: Health Check and Interactive API Docs
**As an** operator or evaluator, **I want to** inspect service health and test endpoints in Swagger UI, **so that** I can verify the service without building a frontend.

**Acceptance Criteria:**
- `GET /actuator/health` returns `200 OK` with status `UP`.
- Swagger UI (`/swagger-ui/index.html`) exposes OpenAPI 3 documentation with JWT Bearer authentication support.

## 3. Explicit Out-of-Scope Items
- Frontend web/mobile UI (Swagger UI serves as the interactive interface).
- Team-level note sharing, folders, tags, and collaborative real-time editing.
- Full-text search engine (Elasticsearch/OpenSearch) or vector embeddings.
- Refresh token rotation store, password reset emails, and MFA.
- File attachments and rich-media uploads.
- Multi-tenant billing, audit log streaming, and admin back-office UI.

## 4. Future Evolution: Adding Team-Level Sharing Safely
Team-level sharing is intentionally omitted from v1 to avoid premature authorization complexity. Because `users` already carry a nullable `team_id` foreign key to `teams`, sharing can be added cleanly later without breaking existing contracts:
1. Add a Flyway migration introducing a `visibility` enum column on `notes` (`PRIVATE` default, `TEAM`) and optionally a `note_shares(note_id, grantee_user_id, permission)` join table for fine-grained sharing.
2. Introduce a dedicated `NoteAccessPolicy` / authorization service replacing direct `ownerId` checks with `canRead(principal, note)` and `canWrite(principal, note)`.
3. Keep `PRIVATE` as the default for all existing and newly created notes so backward compatibility and least-privilege guarantees are preserved.
4. Add team-scoped query methods (`findAccessibleByUser(userId, teamId, pageable)`) and explicit sharing endpoints (`POST /api/notes/{id}/share`).
