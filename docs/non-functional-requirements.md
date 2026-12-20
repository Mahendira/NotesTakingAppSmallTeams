# Non-Functional Requirements

## 1. Security
- **Password Storage:** BCrypt hashing (default strength 10+) via Spring Security `BCryptPasswordEncoder`.
- **Token Security:** Stateless HMAC-SHA256 signed JWT access tokens (`HS256`) with configurable secret (>= 256 bits), strict validation of signature, `iss` (issuer), `aud` (audience), and `exp` (expiration, default 30 minutes).
- **Authorization & IDOR Prevention:** Every note read, list, update, delete, and summarize operation scopes queries to the authenticated user's server-side `userId`. Non-owned note IDs return `404 Not Found` to prevent resource-existence disclosure.
- **OAuth2 / OIDC Safety:** Google ID tokens validated by signature, issuer, audience, expiration, and `email_verified = true`. Accounts map by `(issuer, subject)` and never auto-merge with local accounts by email alone.
- **Secret Hygiene:** No hardcoded production secrets. API keys (`OPENAI_API_KEY`, `JWT_SECRET`, `GOOGLE_CLIENT_SECRET`) are injected via environment variables or managed secrets (DigitalOcean App Platform secrets). Private note content and credentials are never written to application logs.

## 2. Reliability & Fault Tolerance
- **AI Isolation:** External AI summarization is decoupled behind `NoteSummarizationService`. Calls use explicit connect/read timeouts, bounded retries (default 2 retries on transient 5xx/network failures), and input character limits (default 12,000 chars). AI outages never block or corrupt note CRUD.
- **Schema Evolution:** Database schema changes are versioned and applied deterministically via Flyway migrations (`V1__init_schema.sql`).
- **Standardized Error Handling:** Global `@RestControllerAdvice` returns consistent JSON error structures (`timestamp`, `status`, `error`, `message`, `path`, `fieldErrors`) with accurate HTTP status codes.

## 3. Performance & Scalability
- **Pagination & Ordering:** `GET /api/notes` enforces pagination (default `size=20`, capped at `max=100`) and indexed sorting on `(owner_id, updated_at)`.
- **Stateless API Tier:** No server-side HTTP session state is required for JWT-authenticated REST calls, enabling horizontal scaling of stateless containers behind a load balancer.

## 4. Maintainability & Testability
- **Layered Modular Monolith:** Clean separation of `Controller → Service → Repository → Database` with package boundaries per domain (`auth`, `user`, `team`, `note`, `summarization`, `config`, `common`).
- **DTO Separation:** JPA entities are never exposed directly in controller signatures; dedicated request/response records with Jakarta Bean Validation isolate the public contract from persistence internals.
- **Automated Verification:** Unit tests (JUnit 5, Mockito, AssertJ), PostgreSQL integration tests (Testcontainers), security/IDOR tests, and executable Cucumber BDD tests run via Maven without requiring live OpenAI or Google credentials.

## 5. Observability & Deployability
- **Health Endpoint:** Spring Boot Actuator exposes `/actuator/health` for container and DigitalOcean App Platform readiness/liveness probes.
- **Local Persistence:** Runs out of the box locally with file-backed H2 (`./data/notesdb`) in PostgreSQL compatibility mode so data survives restarts with zero external setup.
- **Production Portability:** Multi-stage `Dockerfile`, `docker-compose.yml` (App + PostgreSQL 16), `.do/app.yaml` (DigitalOcean App Platform), and GitHub Actions CI pipeline.
