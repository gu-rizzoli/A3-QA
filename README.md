[![CI](https://github.com/dsjwong/library-management-system/actions/workflows/ci.yml/badge.svg)](https://github.com/dsjwong/library-management-system/actions/workflows/ci.yml)

# Library Management System

A full-stack library management system with three role-based portals: a
**Student/Staff** portal for browsing, borrowing, and reading books; an
**Author** portal for submitting and managing manuscripts; and a
**Librarian** portal for approving submissions and administering the
catalog and user base. Built with Spring Boot, React, and PostgreSQL.

## Screenshots

| | |
|---|---|
| ![Landing page](docs/images/landing-light.png) | ![Student catalog](docs/images/student-catalog-light.png) |
| *Landing page* | *Student catalog* |
| ![Dark mode](docs/images/student-catalog-dark.png) | ![PDF reader with highlights and bookmarks](docs/images/student-pdf-reader.png) |
| *Dark mode* | *In-browser PDF reader* |
| ![Librarian approvals](docs/images/librarian-approvals.png) | ![Author portal](docs/images/author-books.png) |
| *Librarian review queue* | *Author portal* |

## Features

### Student / Staff portal
- Browse the approved catalog and borrow/return books, with a per-user
  active-borrow limit and automatic expiry-driven auto-return
- In-browser PDF reader with highlights and bookmarks
- Reading history with charts, exportable as PDF or CSV
- Book reviews, with AI-assisted sentiment display
- Book requests, including auto-download of papers from arXiv
- Notifications and personalized recommendations

### Author portal
- Submit and manage book manuscripts, including file/cover uploads
- Optional AI-generated book descriptions (Google Gemini)
- Reply to and flag reviews on owned books

### Librarian portal
- Approve or reject pending book submissions
- Manage the full user base
- Review and resolve book requests (priority, manual/alternative resolution)
- Stats dashboards across books, users, and borrowing activity

## Tech Stack

| Layer | Technology |
|---|---|
| Backend | Spring Boot 2.7.18 (Java 17), Spring Security, Spring Data JPA |
| Frontend | React 18, Vite, Mantine 8 |
| Database | PostgreSQL 16, Flyway (versioned migrations) |
| Auth | JWT (stateless), role-based access matrix |
| Testing | JUnit 5, Testcontainers (backend), Vitest (frontend) |

## Quick Start

### Prerequisites
- Java 17
- Maven 3.6+
- Node.js `^20.19.0` or `>=22.12.0`
- Docker (for PostgreSQL and for running backend integration tests)

### 1. Start the database
```bash
docker compose up -d
```
Starts PostgreSQL 16 on **port 5433** (mapped from the container's 5432),
database `library_db`, with a persistent named volume.

### 2. Configure the backend
```bash
cp backend/.env.example backend/.env
```
Edit `backend/.env`:
- `JWT_SECRET` — **required**. Generate one with:
  ```bash
  openssl rand -base64 48
  ```
  The backend fails fast at startup if this is missing or shorter than 32 bytes.
- `GEMINI_API_KEY` — optional. Get a key at
  [Google AI Studio](https://aistudio.google.com/apikey). When left empty,
  AI-dependent features (book descriptions, review sentiment) disable
  cleanly and the rest of the app works normally.

### 3. Run the backend
```bash
cd backend
mvn spring-boot:run
```
Flyway applies all schema migrations automatically on startup — no manual
SQL step is required. Backend runs at `http://localhost:8080`.

### 4. (Optional) Load demo data
```bash
psql "postgresql://postgres:postgres@localhost:5433/library_db" -f database/seed/demo-seed.sql
```
Seeds four demo accounts (metadata only — no book files/covers) and a
handful of approved books. All four accounts share the password `Demo1234!`:

| Username | Role |
|---|---|
| `demo_student` | STUDENT |
| `demo_staff` | STAFF |
| `demo_author` | AUTHOR |
| `demo_librarian` | LIBRARIAN |

### 5. Run the frontend
```bash
cd frontend
npm ci
npm run dev
```
Open `http://localhost:3000`.

## Running Tests

```bash
# Backend: ~170 backend tests (unit + Testcontainers integration) —
# Testcontainers spins up real PostgreSQL containers, so Docker must be running
cd backend && mvn verify

# Frontend: 25 frontend tests, plus lint and a production build
cd frontend && npm run lint && npm test && npm run build
```

## API Documentation

Swagger UI is available while the backend is running:
```
http://localhost:8080/swagger-ui/index.html
```
Disable it in any shared/public deployment with `SPRINGDOC_ENABLED=false`.

## Environment Variables

| Variable | Required | Default | Description |
|---|---|---|---|
| `DB_URL` | No | `jdbc:postgresql://localhost:5432/library_db?...` | JDBC URL. `backend/.env.example` sets this to port 5433 to match `docker-compose.yml`. |
| `DB_USERNAME` | No | `postgres` | PostgreSQL role. |
| `DB_PASSWORD` | No | — | PostgreSQL password. |
| `JWT_SECRET` | **Yes** | — | HS256 signing secret, ≥32 bytes. No default; startup fails without it. |
| `GEMINI_API_KEY` | No | — | Enables AI description generation and sentiment analysis when set. |
| `CORS_ALLOWED_ORIGINS` | No | `http://localhost:3000` | Comma-separated list of allowed origins. |
| `SPRINGDOC_ENABLED` | No | `true` | Toggles Swagger UI / OpenAPI docs. |

## Security Note

Self-registration is **open for all roles, including LIBRARIAN**. This is
intentional: it lets anyone try every portal — including the librarian's
user-management tools and access to unpublished manuscripts — without a
seeded account. `SecurityMatrixIT` asserts this behavior, so it is a tested,
deliberate part of the system, not an oversight.

**Do not deploy this instance to the public internet as-is.** For a real
deployment, gate librarian and author registration behind an invite,
approval step, or admin-only creation flow.

## Known Limitations

- Timestamps are stored without timezone information (server-local); there
  is no UTC normalization.
- Spring Boot stays pinned at 2.7.18, its terminal OSS release. A 3.x
  migration is future work, not scheduled here; its dependency tree carries
  some unpatched CVEs from the 2.7 line, which is acceptable for a demo but
  not for production use.
- No refresh tokens — JWTs expire after 24 hours and the user must log in
  again.
- Book files are stored as PostgreSQL `bytea` columns. This is adequate for
  a demo/portfolio scale; a production system would use object storage
  (e.g. S3) instead.
- The production frontend build needs a reverse proxy configured for
  `/api` (development relies on Vite's dev-server proxy in `vite.config.js`).

## Architecture

```
 React SPA (Vite, Mantine)
        │  REST calls to /api/*
        ▼
 Spring Boot application
   ├─ Security filter chain: stateless JWT auth, role-based
   │  access matrix, ownership checks per resource
   └─ JPA / Flyway-managed schema
        ▼
 PostgreSQL 16
```
- **Security filter chain**: every request passes through a stateless JWT
  filter; `SecurityConfig` enforces a role matrix (STUDENT/STAFF/AUTHOR/
  LIBRARIAN) plus per-resource ownership checks, with 401/403 responses
  serialized to a consistent JSON error envelope.
- **Flyway**: the schema is defined entirely by versioned migrations
  (`V1`–`V13` under `backend/src/main/resources/db/migration`), applied
  automatically on backend startup — there is no manual schema step.

## Team

This project originated as a COMP3111 group assignment:
- **Darren** — Task 1: Student/Staff Portal
- **Alpha** — Task 2: Author Portal
- **Calvin** — Task 3: Librarian Portal

Since the course, the project has been substantially reworked: the frontend
was rebuilt, the security layer hardened, and a full test suite added.

## Documentation

- [API & Security Contracts](docs/CONTRACTS.md) — the authorization matrix,
  ownership rules, and error-envelope contract the backend enforces.

## License

MIT — see [LICENSE](LICENSE).
