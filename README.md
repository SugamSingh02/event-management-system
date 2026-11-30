# EventFlow — Event Management System

EventFlow is a Java-based event-management web application with separate Admin, Organizer, and Attendee roles. It includes a responsive browser UI, REST endpoints, session-based authentication, database-backed event registration, analytics, audit logs, and a Jakarta Servlet report endpoint.

## Stack

- Java 25, Spring Boot 4.1.x, Spring Security
- Spring Data JPA + direct JDBC
- MySQL 8.4, Flyway migrations, HikariCP
- Jakarta Servlet / Filter / Listener
- HTML, CSS, vanilla JavaScript
- Maven

## Features

- Account signup, login, logout, profile editing, BCrypt password storage
- Role-based access control for Admin, Organizer, and Attendee
- Event creation, editing, deletion, listing, search, location filter, and pagination
- Registration/cancellation, seat availability, and transactional locking to prevent overbooking
- Organizer-scoped event management and analytics
- Admin user management, organizer reassignment, and audit-log access
- JDBC analytics, JSON/CSV Servlet report, health endpoint, request tracing headers
- CSRF protection, login rate limiting, session timeout, production secure-cookie setting
- Responsive frontend dashboards and interaction feedback

## Prerequisites

- Java 25
- MySQL 8.4 (local installation or Docker)
- Docker Desktop + Docker Compose for the container workflow

## Run with Docker (local demo)

1. Copy `.env.example` to `.env`.
2. Replace `DB_PASSWORD` and `MYSQL_ROOT_PASSWORD` with different, strong values. Never commit the populated `.env`; only commit `.env.example`.
3. Keep `SPRING_PROFILES_ACTIVE=default` for local HTTP demo mode. The supplied `.env.example` sets `APP_DEMO_SEED_ENABLED=true` for local demo accounts; set it to `false` if you do not want demo records.
4. Run:

   ```bash
   docker compose up --build
   ```

5. Open <http://localhost:8080>.

Docker Compose uses Flyway migrations to create the schema. The MySQL data is persisted in the `mysql_data` volume. Stop the stack with `docker compose down`; to intentionally erase the database volume, use `docker compose down -v` (destructive).

### Local demo accounts

Demo accounts are seeded only when `APP_DEMO_SEED_ENABLED=true`, the database is empty, and the `prod` profile is **not** active. Seeding is disabled by default in `application.properties`; enable it explicitly only for a local demo. The production profile and production code path do not create demo users.

| Role | Email | Password |
|---|---|---|
| Admin | `admin@event.com` | `admin123` |
| Organizer | `organizer@event.com` | `organizer123` |
| Attendee | `attendee@event.com` | `attendee123` |

These are development credentials. Do not use them in a deployment exposed to the internet. The production profile disables demo seeding.

## Run without Docker

1. Create a MySQL database and a database user with permissions for it. Example:

   ```sql
   CREATE DATABASE event_management;
   CREATE DATABASE event_management_test;
   CREATE USER 'event_app'@'localhost' IDENTIFIED BY 'replace-with-a-strong-password';
   GRANT ALL PRIVILEGES ON event_management.* TO 'event_app'@'localhost';
   GRANT ALL PRIVILEGES ON event_management_test.* TO 'event_app'@'localhost';
   FLUSH PRIVILEGES;
   ```

2. Set environment variables in PowerShell (adjust credentials):

   ```powershell
   $env:DB_URL = "jdbc:mysql://localhost:3306/event_management?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC"
   $env:DB_USERNAME = "event_app"
   $env:DB_PASSWORD = "replace-with-a-strong-password"
   # Optional: load the documented demo users/events in a local empty database.
   $env:APP_DEMO_SEED_ENABLED = "true"
   ```

3. Start the app:

   ```powershell
   .\mvnw.cmd spring-boot:run
   ```

Flyway runs the database migrations on startup. `database/schema.sql` is provided as a reference/manual setup schema; the application migration files are the canonical schema source for fresh installations.

## Testing

Tests use a MySQL database named `event_management_test`. Ensure the test DB and credentials are available, then run:


```bash
./mvnw test
```

On Windows PowerShell:

```powershell
.\mvnw.cmd test
```

The test profile uses Hibernate schema creation for the test database, enables demo fixtures needed by integration tests, and disables Flyway. The test suite includes controller/API, service/domain, JDBC, Servlet and user-management tests. Run it locally with JDK 25 and the MySQL test database configured; this package revision has not had a full Maven run in the current environment.

## API reference

The OpenAPI document is available at:

- `GET /api/docs/openapi.json`

Health endpoints:

- `GET /api/health` — public minimal status (`UP`/`DOWN`) for availability checks.
- `GET /api/analytics/health/details` — administrator-only database metadata and Servlet runtime diagnostics.

### Main routes

| Method | Route | Access |
|---|---|---|
| POST | `/api/users/register` | Public attendee signup |
| POST | `/api/users/login` | Public login (CSRF required) |
| GET | `/api/users/me` | Current account |
| GET / POST | `/api/users` | Admin |
| GET / PUT / DELETE | `/api/users/{id}` | Admin / owner for reads and profile updates; delete Admin-only |
| GET | `/api/events` | Public |
| GET | `/api/events/search` | Public, pagination/filtering |
| GET | `/api/events/{id}` | Public |
| POST | `/api/events` | Admin / Organizer |
| PUT / DELETE | `/api/events/{id}` | Admin / owning Organizer |
| GET | `/api/registrations` | Authenticated, role-scoped |
| GET | `/api/registrations/event/{eventId}` | Authenticated, role-scoped |
| GET | `/api/registrations/user/{userId}` | Authenticated, role-scoped |
| POST | `/api/registrations` | Attendee |
| DELETE | `/api/registrations/{id}` | Authenticated, service-level scope checks |
| GET | `/api/analytics/summary` | Admin / Organizer |
| GET | `/api/analytics/audit-logs` | Admin |
| PUT | `/api/analytics/events/{eventId}/organizer` | Admin |
| GET / POST | `/servlets/event-report` | Admin / Organizer |
| POST | `/logout` | Authenticated session |

### CSRF and session authentication

Authentication is session-based. For state-changing requests, first request `GET /csrf` and send the value of the `XSRF-TOKEN` cookie in the `X-XSRF-TOKEN` request header. The frontend already handles this flow. A session cookie (`JSESSIONID`) is used after login. Requests from a separate frontend origin require matching `CORS_ALLOWED_ORIGINS` configuration.

## Production profile

For a deployment behind HTTPS, set `SPRING_PROFILES_ACTIVE=prod` and provide secrets through the deployment's secret/environment management system, not committed files. The production profile:

- disables demo seeding
- suppresses SQL and detailed error messages
- sets the session cookie `Secure` flag

### Initial production administrator

Because demo seeding is disabled in production, provision the first admin deliberately. On the first startup only, set these environment variables in your deployment secrets:

```text
APP_BOOTSTRAP_ADMIN_ENABLED=true
APP_BOOTSTRAP_ADMIN_NAME=Initial Administrator
APP_BOOTSTRAP_ADMIN_EMAIL=admin@example.com
APP_BOOTSTRAP_ADMIN_PHONE=...
APP_BOOTSTRAP_ADMIN_PASSWORD=<strong password, at least 12 characters>
```

The bootstrap creates an `ADMIN` only if no admin already exists. It fails startup if the required values are incomplete or the email belongs to a non-admin account. After initial provisioning, set `APP_BOOTSTRAP_ADMIN_ENABLED=false` and remove the bootstrap password from the deployment environment.

Use HTTPS at the reverse proxy, set a restrictive CORS origin list, replace all credentials, configure backups and monitoring, and review firewall/network access. Do **not** run the `prod` profile over plain HTTP: secure session cookies will not be sent by browsers over HTTP. This repository does not include a production reverse-proxy or cloud deployment configuration.

## Repository structure

```text
src/main/java/      Java application, controllers, services, entities, JDBC, Servlet components
src/main/resources/  application config, Flyway migrations, frontend assets
src/test/java/       automated tests
database/            reference schema
Dockerfile           multi-stage container build
docker-compose.yml    local MySQL + application stack
```

## Project verification checklist

- [ ] Start the app and check `/api/health` returns `{ "status": "UP" }`.
- [ ] Log in as Admin; create an Organizer and verify role controls.
- [ ] Log in as Organizer; create/edit/delete an event and check ownership restrictions.
- [ ] Log in as Attendee; register and cancel; verify seats change.
- [ ] Attempt registration after seats are full and verify it is rejected.
- [ ] Check analytics, audit logs, JSON report, and CSV report.
- [ ] Confirm CSRF rejection for state-changing requests without the token.
- [ ] Run automated tests and review results.
- [ ] Test a fresh database and confirm Flyway migrations; enable `APP_DEMO_SEED_ENABLED=true` to verify local demo seeding.
- [ ] Test the production profile behind HTTPS before deployment.
