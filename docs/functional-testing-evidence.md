# Functional Testing Evidence

End-to-end functional verification of the **Notes Taking REST API for Small Teams** executed interactively through Swagger UI (`/swagger-ui/index.html`) against a live local Spring Boot instance using the default file-backed H2 persistence (`./data/notesdb`).

## Test Environment

| Property | Value |
| :--- | :--- |
| **Application** | `NotesTakingAppSmallTeams` (Spring Boot 3.4.5, Java 21) |
| **Base Revision** | `devin/1797766871-notes-taking-backend` (`fcb30ac`) |
| **Base URL** | `http://localhost:8080` |
| **Swagger UI** | `http://localhost:8080/swagger-ui/index.html` |
| **Persistence** | Default local file-backed H2 (`jdbc:h2:file:./data/notesdb;MODE=PostgreSQL`) |
| **AI Provider Config** | Default `AI_PROVIDER=openai` with placeholder `OPENAI_API_KEY=YOUR_OPENAI_API_KEY_PLACEHOLDER` |
| **Test Date (UTC)** | 2026-12-20 |

### Test Actors & Entities

- **User X (Owner):** Alice Chen (`alice@smallteam.dev`, User ID: `6a04e29a-f11c-4ee3-a1ea-2d6df737e407`)
- **User Y (Same-Team Peer):** Bob Patel (`bob@smallteam.dev`, User ID: `99372181-c2c1-43ab-adb0-11743b0ea6f4`)
- **Shared Team:** `Platform Engineering` (Team ID: `f42ad457-402c-4fe3-be44-50705705ebc0`)
- **Test Note (Owned by User X):** `9cb791c0-ba32-4734-88cc-7a138f80a3d0`

## Summary of Results

| # | Workflow | Actor | Endpoint | Expected | Observed | Verdict |
| :---: | :--- | :--- | :--- | :---: | :---: | :---: |
| 0 | Swagger UI Overview | Unauthenticated | `GET /swagger-ui/index.html` | `200 OK` | `200 OK` | PASS |
| 1 | Register User X | Public | `POST /api/auth/register` | `201 Created` | `201 Created` | PASS |
| 2 | Login User X | Public | `POST /api/auth/login` | `200 OK` | `200 OK` | PASS |
| 3 | Swagger UI Bearer Auth | User X | Authorize modal (`bearerAuth`) | Authorized | Authorized | PASS |
| 4 | Retrieve User Profile | User X | `GET /api/users/me` | `200 OK` | `200 OK` | PASS |
| 5 | Create Note | User X | `POST /api/notes` | `201 Created` | `201 Created` | PASS |
| 6 | List Own Notes | User X | `GET /api/notes` | `200 OK` (1 item) | `200 OK` (1 item) | PASS |
| 7 | Get Own Note by ID | User X | `GET /api/notes/{id}` | `200 OK` | `200 OK` | PASS |
| 8 | Update Own Note | User X | `PUT /api/notes/{id}` | `200 OK` | `200 OK` | PASS |
| 9 | Register & Login User Y (Same Team) | Public | `POST /api/auth/register`, `POST /api/auth/login` | `201` / `200` | `201` / `200` | PASS |
| 10 | Isolation: List Notes as User Y | User Y | `GET /api/notes` | `200 OK` (0 items) | `200 OK` (0 items) | PASS |
| 11 | Isolation: Get User X's Note as User Y | User Y | `GET /api/notes/{id}` | `404 Not Found` | `404 Not Found` | PASS |
| 12 | Isolation: Update User X's Note as User Y | User Y | `PUT /api/notes/{id}` | `404 Not Found` | `404 Not Found` | PASS |
| 13 | Isolation: Summarize User X's Note as User Y | User Y | `POST /api/notes/{id}/summarize` | `404 Not Found` | `404 Not Found` | PASS |
| 14 | Isolation: Delete User X's Note as User Y | User Y | `DELETE /api/notes/{id}` | `404 Not Found` | `404 Not Found` | PASS |
| 15 | AI Summarization with Placeholder Key | User X | `POST /api/notes/{id}/summarize` | `503 Service Unavailable` + note intact | `503 Service Unavailable` + note intact | PASS |
| 16 | Delete Own Note | User X | `DELETE /api/notes/{id}` | `204 No Content` (follow-up `GET` -> `404`) | `204 No Content` (follow-up `GET` -> `404`) | PASS |

**Overall Verdict:** 17 / 17 checks **PASSED**.

---

## Detailed Workflow Evidence

### 0. Swagger UI Overview

Loaded `http://localhost:8080/swagger-ui/index.html` and confirmed all API groups (`Authentication`, `Notes`, `Users`) and the `Authorize` control render cleanly.

![Swagger UI Overview](screenshots/00-swagger-ui-overview.png)

---

### 1. User Registration — User X (`POST /api/auth/register`)

- **Request:**
  ```json
  {
    "email": "alice@smallteam.dev",
    "password": "StrongPass!2026",
    "displayName": "Alice Chen",
    "teamName": "Platform Engineering"
  }
  ```
- **Observed Response (`201 Created`):** Created user `6a04e29a-f11c-4ee3-a1ea-2d6df737e407` with `authProvider: "LOCAL"`, `teamId: "f42ad457-402c-4fe3-be44-50705705ebc0"`, `teamName: "Platform Engineering"`, and returned a signed `Bearer` JWT (`expiresInSeconds: 1800`).
- **Verdict:** **PASS**

![Register User X](screenshots/01-register-user-x.png)

---

### 2. User Login — User X (`POST /api/auth/login`)

- **Request:**
  ```json
  {
    "email": "alice@smallteam.dev",
    "password": "StrongPass!2026"
  }
  ```
- **Observed Response (`200 OK`):** Authenticated Alice Chen against the BCrypt-hashed password in H2 and issued a fresh `Bearer` JWT (`expiresInSeconds: 1800`) along with her user/team metadata.
- **Verdict:** **PASS**

![Login User X](screenshots/02-login-user-x.png)

---

### 3. JWT Bearer Authorization in Swagger UI

- **Action:** Opened the Swagger UI **Authorize** modal, pasted User X's `accessToken` into `bearerAuth (http, Bearer)`, and clicked **Authorize**.
- **Observed State:** Modal confirms `Authorized`, and all protected endpoint lock icons update to locked.
- **Verdict:** **PASS**

![Authorize User X in Swagger UI](screenshots/03-authorize-user-x.png)

---

### 4. Profile Retrieval — User X (`GET /api/users/me`)

- **Request:** `GET /api/users/me` with User X's `Authorization: Bearer <token>` header.
- **Observed Response (`200 OK`):** Returned Alice Chen's profile (`id: "6a04e29a-f11c-4ee3-a1ea-2d6df737e407"`, `email: "alice@smallteam.dev"`, `teamName: "Platform Engineering"`).
- **Verdict:** **PASS**

![Get Profile User X](screenshots/04-get-profile-user-x.png)

---

### 5. Create Note — User X (`POST /api/notes`)

- **Request:**
  ```json
  {
    "title": "Sprint 14 Planning Notes",
    "content": "Finalize file-backed H2 persistence, verify JWT Bearer flow in Swagger UI, confirm cross-user isolation within the same team, and prepare DigitalOcean deployment spec."
  }
  ```
- **Observed Response (`201 Created`):** Persisted note `9cb791c0-ba32-4734-88cc-7a138f80a3d0` owned by `6a04e29a-f11c-4ee3-a1ea-2d6df737e407` with `createdAt` and `updatedAt` timestamps.
- **Verdict:** **PASS**

![Create Note User X](screenshots/05-create-note-user-x.png)

---

### 6. List Notes — User X (`GET /api/notes`)

- **Request:** `GET /api/notes` as User X.
- **Observed Response (`200 OK`):** Returned paginated response with `totalElements: 1`, `totalPages: 1`, `hasNext: false`, containing User X's note `9cb791c0-ba32-4734-88cc-7a138f80a3d0`.
- **Verdict:** **PASS**

![List Notes User X](screenshots/06-list-notes-user-x.png)

---

### 7. Get Note by ID — User X (`GET /api/notes/{id}`)

- **Request:** `GET /api/notes/9cb791c0-ba32-4734-88cc-7a138f80a3d0` as User X.
- **Observed Response (`200 OK`):** Returned the full note payload matching the created title, content, and owner ID.
- **Verdict:** **PASS**

![Get Note User X](screenshots/07-get-note-user-x.png)

---

### 8. Update Note — User X (`PUT /api/notes/{id}`)

- **Request:**
  ```json
  {
    "title": "Sprint 14 Planning Notes (Updated)",
    "content": "Updated action items: H2 persistence verified, Swagger UI functional tests executed, release checklist approved."
  }
  ```
- **Observed Response (`200 OK`):** Returned updated `title`, updated `content`, original `createdAt` (`2026-12-20T12:05:08.352399Z`), and newer `updatedAt` (`2026-12-20T12:05:13.672578424Z`).
- **Verdict:** **PASS**

![Update Note User X](screenshots/08-update-note-user-x.png)

---

### 9. Cross-User Isolation Setup — Register & Login User Y in the Same Team

- **Request (`POST /api/auth/register`):**
  ```json
  {
    "email": "bob@smallteam.dev",
    "password": "StrongPass!2026",
    "displayName": "Bob Patel",
    "teamName": "Platform Engineering"
  }
  ```
- **Observed Response (`201 Created`):** Created User Y (`99372181-c2c1-43ab-adb0-11743b0ea6f4`) assigned to the **same team ID** (`f42ad457-402c-4fe3-be44-50705705ebc0`, `Platform Engineering`) as User X. User Y then logged in via `POST /api/auth/login` (`200 OK`) and Swagger UI was re-authorized with User Y's Bearer JWT.
- **Verdict:** **PASS**

![Register User Y](screenshots/09-register-user-y.png)

---

### 10. Cross-User Isolation — User Y Lists Notes (`GET /api/notes`)

- **Request:** `GET /api/notes` authorized as User Y.
- **Observed Response (`200 OK`):** Returned `items: []`, `totalElements: 0`, confirming User X's note is not exposed to another member of the same team.
- **Verdict:** **PASS**

![User Y List Notes Empty](screenshots/10-user-y-list-notes-empty.png)

---

### 11. Cross-User Isolation — User Y Cannot Read User X's Note (`GET /api/notes/{id}`)

- **Request:** `GET /api/notes/9cb791c0-ba32-4734-88cc-7a138f80a3d0` authorized as User Y.
- **Observed Response (`404 Not Found`):**
  ```json
  {
    "status": 404,
    "error": "Not Found",
    "message": "Note not found",
    "path": "/api/notes/9cb791c0-ba32-4734-88cc-7a138f80a3d0"
  }
  ```
  Returns `404` (rather than `403`) to avoid leaking note existence across users.
- **Verdict:** **PASS**

![User Y Get User X Note 404](screenshots/11-user-y-get-user-x-note-404.png)

---

### 12. Cross-User Isolation — User Y Cannot Update User X's Note (`PUT /api/notes/{id}`)

- **Request:** `PUT /api/notes/9cb791c0-ba32-4734-88cc-7a138f80a3d0` authorized as User Y with unauthorized edit payload.
- **Observed Response (`404 Not Found`):** Rejected with `"Note not found"`; User X's note remained unchanged.
- **Verdict:** **PASS**

![User Y Update User X Note 404](screenshots/12-user-y-update-user-x-note-404.png)

---

### 13. Cross-User Isolation — User Y Cannot Summarize User X's Note (`POST /api/notes/{id}/summarize`)

- **Request:** `POST /api/notes/9cb791c0-ba32-4734-88cc-7a138f80a3d0/summarize` authorized as User Y.
- **Observed Response (`404 Not Found`):** Ownership check ran before AI summarization and returned `"Note not found"`.
- **Verdict:** **PASS**

![User Y Summarize User X Note 404](screenshots/13-user-y-summarize-user-x-note-404.png)

---

### 14. Cross-User Isolation — User Y Cannot Delete User X's Note (`DELETE /api/notes/{id}`)

- **Request:** `DELETE /api/notes/9cb791c0-ba32-4734-88cc-7a138f80a3d0` authorized as User Y.
- **Observed Response (`404 Not Found`):** Rejected with `"Note not found"`; User X's note remained intact.
- **Verdict:** **PASS**

![User Y Delete User X Note 404](screenshots/14-user-y-delete-user-x-note-404.png)

---

### 15. AI Summarization with Placeholder `OPENAI_API_KEY` (`POST /api/notes/{id}/summarize`)

- **Action:** Switched Swagger UI Bearer authorization back to User X and called `POST /api/notes/9cb791c0-ba32-4734-88cc-7a138f80a3d0/summarize`.
- **Observed Response (`503 Service Unavailable`):**
  ```json
  {
    "status": 503,
    "error": "Service Unavailable",
    "message": "OpenAI API key is not configured (placeholder active). Set OPENAI_API_KEY or switch AI_PROVIDER=stub.",
    "path": "/api/notes/9cb791c0-ba32-4734-88cc-7a138f80a3d0/summarize"
  }
  ```
- **Data Integrity Check:** A subsequent `GET /api/notes/9cb791c0-ba32-4734-88cc-7a138f80a3d0` as User X returned `200 OK` with the updated title and content completely intact and uncorrupted.
- **Verdict:** **PASS**

![Summarize Note with Placeholder Key 503](screenshots/15-summarize-note-placeholder-503.png)

---

### 16. Delete Note — Owner User X (`DELETE /api/notes/{id}`)

- **Request:** `DELETE /api/notes/9cb791c0-ba32-4734-88cc-7a138f80a3d0` authorized as owner User X.
- **Observed Response (`204 No Content`):** Note deleted cleanly.
- **Post-Delete Verification:** A follow-up `GET /api/notes/9cb791c0-ba32-4734-88cc-7a138f80a3d0` as User X returned `404 Not Found` (`"Note not found"`).
- **Verdict:** **PASS**

![Delete Note User X](screenshots/16-delete-note-user-x.png)
