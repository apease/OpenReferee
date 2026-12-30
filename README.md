# OpenReferee

A free, web-based application for managing paper submission, peer review and acceptance for scientific journals and conferences.

**Status:** phase 1 of [PLAN.md](PLAN.md) (foundation: project setup, database, login, roles and audit log) is built.

## Layout

| Path | Contents |
|---|---|
| `backend/` | Spring Boot application (Java 21, Maven), REST API under `/api` |
| `backend/src/main/resources/db/migration/` | Flyway migrations for PostgreSQL |
| `api/openapi.json` | The API spec, written by `OpenApiSpecTest`; the frontend's client is generated from it |
| `frontend/` | React and TypeScript client (Vite) |
| `docker-compose.yml` | PostgreSQL for local development |

## Running locally

Requirements: JDK 21 or later, Maven, Node.js 20 or later, and Docker.

Start PostgreSQL, either with Compose:

```bash
docker compose up -d
```

or with plain Docker:

```bash
docker run -d --name openreferee-db -e POSTGRES_DB=openreferee -e POSTGRES_USER=openreferee -e POSTGRES_PASSWORD=openreferee -p 5432:5432 -v openreferee-pgdata:/var/lib/postgresql postgres:18
```

Start the backend on port 8080. The `dev` profile creates the administrator account in
`backend/src/main/resources/application-dev.yml` on first start:

```bash
cd backend && SPRING_PROFILES_ACTIVE=dev mvn spring-boot:run
```

Start the frontend on port 5173; it proxies `/api` to the backend:

```bash
cd frontend && npm install && npm run dev
```

Outside development, create the first administrator by setting `OPENREFEREE_ADMIN_EMAIL` and
`OPENREFEREE_ADMIN_PASSWORD`. The database connection is set with `DATABASE_URL`,
`DATABASE_USER` and `DATABASE_PASSWORD`.

## Tests

```bash
cd backend && mvn test
```

The tests start their own PostgreSQL with Testcontainers, so Docker must be running. They also
rewrite `api/openapi.json`; after an API change, regenerate the frontend types and commit both:

```bash
cd frontend && npm run gen:api && npm run build
```

## Security model

- Sign-in is by email and password, with a session cookie. State-changing requests must echo
  the `XSRF-TOKEN` cookie in an `X-XSRF-TOKEN` header; the generated client does this.
- Administrator is a system-wide flag. Editor, reviewer and submitter are roles held per venue.
- Every request reloads the user from the database, so disabling an account or removing a role
  takes effect immediately. All access checks go through `AccessService`.
- The audit log is append-only: the database rejects updates, deletes and truncation. An
  administrator acting without the venue role a task needs is let through and logged as an
  override.
