# Assumptions

1. **Target Scale:** The system serves several small teams (dozens to low hundreds of users). A single Spring Boot modular monolith with a relational database easily handles this workload with minimal operational overhead.
2. **Individual Accounts:** Every user authenticates with their own individual account (either local email/password or Google OAuth2/OIDC). Shared team logins are not supported.
3. **Private Notes by Default with Opt-In Sharing:** Every note has a single owner (`owner_id`) and defaults to `PRIVATE`. Owners can explicitly switch a note to `TEAM` visibility (`READ` or `EDIT` for all teammates) or grant/revoke per-user shares (`READ` or `EDIT`).
4. **Team Membership Scope:** Registered users can belong to a team (`teams` table). Team membership grants access *only* to notes whose owner explicitly enabled `TEAM` visibility for that team; `PRIVATE` notes remain strictly isolated from teammates.
5. **Interactive Interface:** No frontend application is built in v1. Springdoc OpenAPI / Swagger UI (`/swagger-ui/index.html`) serves as the primary interactive interface for exploring and testing endpoints.
6. **Database Strategy:**
   - **Local Development:** File-backed H2 (`./data/notesdb` in `MODE=PostgreSQL`) provides persistent local storage without requiring a local database installation.
   - **Production / Docker / CI Integration Tests:** PostgreSQL 16 is used via the `postgres` Spring profile, Docker Compose, DigitalOcean Managed PostgreSQL, and Testcontainers.
7. **AI Summarization:**
   - Summarization is an optional enhancement and never blocks CRUD operations.
   - Initial configuration ships with explicit placeholder values for OpenAI API details and `OPENAI_API_KEY`.
   - A deterministic `stub` provider (`AI_PROVIDER=stub`) is available for offline local demos and automated BDD tests.
8. **Google OAuth2 / OIDC:**
   - Google credentials (`GOOGLE_CLIENT_ID`, `GOOGLE_CLIENT_SECRET`) ship as placeholders and are configured by the operator in Google Cloud Console before enabling browser login.
   - Automated tests verify OIDC user mapping and account-linking policy without calling live Google servers.
9. **Deployment Readiness:** The repository includes DigitalOcean App Platform configuration (`.do/app.yaml`), `Dockerfile`, and `docker-compose.yml`, prepared for deployment but not deployed automatically during local development.
