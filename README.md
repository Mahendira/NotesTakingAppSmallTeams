# NotesTakingAppSmallTeams

A production-ready **Notes Taking REST API for Small Teams** built with Java 21, Spring Boot 3.4, Spring Security (JWT + Google OAuth2/OIDC), Spring Data JPA, Flyway, H2 (local file-backed persistence), PostgreSQL (Docker / DigitalOcean), Springdoc OpenAPI / Swagger UI, Testcontainers, and Cucumber BDD.

## Documentation
- [Functional Requirements](docs/functional-requirements.md) — user stories, acceptance criteria, visibility & sharing rules, and out-of-scope items
- [Non-Functional Requirements](docs/non-functional-requirements.md) — security, reliability, performance, maintainability
- [Assumptions](docs/assumptions.md) — initial system scope and operational assumptions
- [Architecture](docs/architecture.md) — layered modular monolith, data model (`V1` + `V2` sharing schema), Mermaid system/ER/auth diagrams, JWT & Google OAuth2/OIDC setup, access control, OpenAI summarization design
- [Note Sharing Architecture & Workflows](docs/note-sharing-architecture.md) — permission matrix, Mermaid architecture/ER/sequence/authorization diagrams for `PRIVATE`/`TEAM` and per-user sharing, concurrency handling, and proposed v2 hardening roadmap
- [Tradeoffs](docs/tradeoffs.md) — architectural alternatives and key decisions
- [Functional Testing Evidence](docs/functional-testing-evidence.md) — Swagger UI end-to-end functional test report with screenshots (registration, login, note CRUD, cross-user isolation, and AI summarization placeholder handling)
- [Copilot Concurrency Review Note](docs/copilot-review-note.md) — concurrency findings and fixes for registration, team creation, and Google OIDC provisioning

## Note Visibility & Sharing Model

- **Default (`PRIVATE`):** Newly created notes are private and accessible only to their owner. Unauthorized users receive `404 Not Found`.
- **Share with entire team (`TEAM`):** The owner can switch a note to `TEAM` visibility (`PUT /api/notes/{id}/visibility`) with either `READ` (default) or `EDIT` permission for all members of the owner's team. Switching back to `PRIVATE` immediately revokes team-wide access.
- **Share with specific user(s):** The owner can grant, update, list, or revoke per-user shares (`READ` or `EDIT`) by target `email` or `userId` via `/api/notes/{id}/shares`.
- **Authorization rules:**
  - `READ`: can view and summarize (`POST /api/notes/{id}/summarize`); edit (`PUT`) and delete (`DELETE`) return `403 Forbidden`.
  - `EDIT`: can view, summarize, and update title/content; delete and sharing/visibility management remain owner-only (`403 Forbidden`).
  - `OWNER`: full control (read, edit, summarize, delete, visibility changes, and per-user share management).

## REST API Endpoints

| Method | Path | Auth | Description |
| :--- | :--- | :--- | :--- |
| `POST` | `/api/auth/register` | Public | Register a local account (email, password, displayName, optional teamName) and receive a JWT |
| `POST` | `/api/auth/login` | Public | Authenticate with email/password and receive a JWT |
| `GET` | `/oauth2/authorization/google` | Public (Browser) | Start Google OAuth2/OIDC Authorization Code login |
| `GET` | `/api/users/me` | Bearer JWT | Return current authenticated user profile and team membership |
| `POST` | `/api/notes` | Bearer JWT | Create a note owned by the caller (defaults to `PRIVATE`; optionally `TEAM` with `READ`/`EDIT`) |
| `GET` | `/api/notes` | Bearer JWT | List accessible notes (`scope=all\|owned\|shared`, paginated & sorted) |
| `GET` | `/api/notes/{id}` | Bearer JWT | Retrieve a note if owned or shared (`404` if missing or inaccessible) |
| `PUT` | `/api/notes/{id}` | Bearer JWT | Update a note (`OWNER` or `EDIT`; `403` for `READ`-only, `404` if inaccessible) |
| `DELETE` | `/api/notes/{id}` | Bearer JWT | Delete a note (owner-only; `403` for collaborators, `404` if inaccessible) |
| `POST` | `/api/notes/{id}/summarize` | Bearer JWT | Summarize an accessible note via configured AI provider |
| `PUT` | `/api/notes/{id}/visibility` | Bearer JWT | Switch note visibility between `PRIVATE` and `TEAM` (`READ`\|`EDIT`, owner-only) |
| `GET` | `/api/notes/{id}/shares` | Bearer JWT | List explicit per-user shares on a note (owner-only) |
| `POST` | `/api/notes/{id}/shares` | Bearer JWT | Grant or update a per-user share (`READ`\|`EDIT`) by `email` or `userId` (owner-only) |
| `DELETE` | `/api/notes/{id}/shares/{userId}` | Bearer JWT | Revoke a specific user's share on a note (owner-only) |
| `GET` | `/actuator/health` | Public | Readiness/liveness health check |

## Quick Start (Local Persistence with H2 + Swagger UI)

By default, the application uses **file-backed H2** (`./data/notesdb` in `MODE=PostgreSQL`), so notes persist across restarts with zero external database setup.

```bash
mvn spring-boot:run
```

- **Swagger UI:** `http://localhost:8080/swagger-ui/index.html` (or `http://localhost:8080/`)
- **OpenAPI JSON:** `http://localhost:8080/v3/api-docs`
- **Health Check:** `http://localhost:8080/actuator/health`
- **H2 Console (local profile only):** `http://localhost:8080/h2-console` (JDBC URL: `jdbc:h2:file:./data/notesdb`)

### Using Swagger UI to Create and Manage Notes
1. Open `/swagger-ui/index.html`.
2. Expand `POST /api/auth/register`, click **Try it out**, submit a user payload, and copy the returned `accessToken`.
3. Click the **Authorize** button (top right), paste the `accessToken`, and click **Authorize**.
4. Call `GET /api/users/me` and `/api/notes/**` endpoints directly from Swagger UI.

## AI Summarization Configuration (Placeholders)

OpenAI API details and credentials are configured as placeholders in `src/main/resources/application.yml` and `.env.example`:

- `AI_PROVIDER`: `openai` (default) or `stub` (deterministic offline summary without external API calls)
- `OPENAI_API_URL`: `https://api.openai.com/v1/chat/completions`
- `OPENAI_API_KEY`: `YOUR_OPENAI_API_KEY_PLACEHOLDER`
- `OPENAI_MODEL`: `gpt-4o-mini`

While `OPENAI_API_KEY` remains a placeholder, `POST /api/notes/{id}/summarize` safely returns `503 Service Unavailable` without affecting note CRUD. To try summarization locally without an API key, run with:

```bash
AI_PROVIDER=stub mvn spring-boot:run
```

## Running with Docker Compose (PostgreSQL 16)

```bash
docker compose up --build
```

This starts PostgreSQL 16 and the Spring Boot API using the `postgres` profile on `http://localhost:8080`.

## Running Automated Tests

All tests run without live OpenAI or Google credentials.

```bash
# Run all tests (Unit + PostgreSQL Testcontainers Integration + Security + Cucumber BDD)
mvn test

# Run Unit tests only
mvn test -Dtest="*UnitTest"

# Run PostgreSQL Testcontainers Integration & Security tests
mvn test -Dtest="*IntegrationTest"

# Run Cucumber BDD tests only
mvn test -Dtest="CucumberBddTest"
```

## DigitalOcean App Platform Deployment

The repository includes `.do/app.yaml`, a multi-stage `Dockerfile`, and `.github/workflows/deploy.yml` configured for DigitalOcean App Platform with a managed PostgreSQL 16 database and `/actuator/health` probes.

1. Connect the `Mahendira/NotesTakingAppSmallTeams` repository in DigitalOcean App Platform (so DigitalOcean can pull from GitHub).
2. Add GitHub Actions secrets in **Settings → Secrets and variables → Actions**:
   - `DIGITALOCEAN_ACCESS_TOKEN` (required — DigitalOcean Personal Access Token with write scope)
   - `JWT_SECRET` (required — random 32+ byte secret)
   - `OPENAI_API_KEY` (optional — enables live AI summarization; without it `/summarize` returns `503`)
   - `GOOGLE_CLIENT_ID` and `GOOGLE_CLIENT_SECRET` (optional — enables Google OAuth2/OIDC)
   - Optional repository variable: `APP_OAUTH2_SUCCESS_REDIRECT_URI`
3. Push to `main` or run the **Deploy to DigitalOcean** workflow manually via `workflow_dispatch` (or run `doctl apps create --spec .do/app.yaml`).
4. If using Google OAuth2/OIDC, add `https://<your-app-domain>/login/oauth2/code/google` to Google Cloud Console Authorized Redirect URIs.
