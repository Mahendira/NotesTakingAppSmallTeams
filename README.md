# NotesTakingAppSmallTeams

A production-ready **Notes Taking REST API for Small Teams** built with Java 21, Spring Boot 3.4, Spring Security (JWT + Google OAuth2/OIDC), Spring Data JPA, Flyway, H2 (local file-backed persistence), PostgreSQL (Docker / DigitalOcean), Springdoc OpenAPI / Swagger UI, Testcontainers, and Cucumber BDD.

## Documentation
- [Functional Requirements](docs/functional-requirements.md) — user stories, acceptance criteria, out-of-scope items, and future team-sharing path
- [Non-Functional Requirements](docs/non-functional-requirements.md) — security, reliability, performance, maintainability
- [Assumptions](docs/assumptions.md) — initial system scope and operational assumptions
- [Architecture](docs/architecture.md) — layered modular monolith, data model, JWT & Google OAuth2/OIDC setup, OpenAI summarization design
- [Tradeoffs](docs/tradeoffs.md) — architectural alternatives and key decisions
- [Functional Testing Evidence](docs/functional-testing-evidence.md) — Swagger UI end-to-end functional test report with screenshots (registration, login, note CRUD, cross-user isolation, and AI summarization placeholder handling)
- [Copilot Concurrency Review Note](docs/copilot-review-note.md) — concurrency findings and fixes for registration, team creation, and Google OIDC provisioning

## REST API Endpoints

| Method | Path | Auth | Description |
| :--- | :--- | :--- | :--- |
| `POST` | `/api/auth/register` | Public | Register a local account (email, password, displayName, optional teamName) and receive a JWT |
| `POST` | `/api/auth/login` | Public | Authenticate with email/password and receive a JWT |
| `GET` | `/oauth2/authorization/google` | Public (Browser) | Start Google OAuth2/OIDC Authorization Code login |
| `GET` | `/api/users/me` | Bearer JWT | Return current authenticated user profile and team membership |
| `POST` | `/api/notes` | Bearer JWT | Create a private note owned by the caller |
| `GET` | `/api/notes` | Bearer JWT | List caller's own notes (paginated & sorted) |
| `GET` | `/api/notes/{id}` | Bearer JWT | Retrieve caller's own note (`404` if missing or owned by another user) |
| `PUT` | `/api/notes/{id}` | Bearer JWT | Update caller's own note |
| `DELETE` | `/api/notes/{id}` | Bearer JWT | Delete caller's own note |
| `POST` | `/api/notes/{id}/summarize` | Bearer JWT | Summarize caller's own note via configured AI provider |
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

## DigitalOcean App Platform Deployment (Ready, Not Yet Deployed)

The repository includes `.do/app.yaml` and a multi-stage `Dockerfile` configured for DigitalOcean App Platform with a managed PostgreSQL 16 database and `/actuator/health` probes.

1. Connect the `Mahendira/NotesTakingAppSmallTeams` repository in DigitalOcean App Platform (or run `doctl apps create --spec .do/app.yaml`).
2. Configure the secret environment variables in DigitalOcean:
   - `JWT_SECRET` (random 32+ byte secret)
   - `OPENAI_API_KEY` (when enabling live AI summarization)
   - `GOOGLE_CLIENT_ID` and `GOOGLE_CLIENT_SECRET` (when enabling Google OAuth2/OIDC)
3. Update Google Cloud Console Authorized Redirect URI to `https://<your-app-domain>/login/oauth2/code/google`.
