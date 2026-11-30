# EventFlow completion and verification notes

## Changes made for this handoff

- Expanded `/api/docs/openapi.json` from a short endpoint list to an OpenAPI 3.0.3 document with route descriptions, query/path parameters, request schemas, session/CSRF security schemes, and common response codes.
- Added a focused test for the OpenAPI document's major routes and schemas.
- Restricted demo-data seeding to non-production profiles (`@Profile("!prod")`). Added an opt-in, password-strength-checked first-admin bootstrap for deployments with no ADMIN account; disable it after provisioning.
- Removed Docker Compose fallback passwords; Compose now requires `DB_PASSWORD` and `MYSQL_ROOT_PASSWORD` to be set.
- Changed Docker Compose's default Spring profile to local/default so the local HTTP demo can use non-secure cookies. Production profile requires HTTPS.
- Docker build/runtime and `pom.xml` target Java 25; installed `curl` so the Docker healthcheck works in the runtime image.
- Removed the redundant Compose schema bind mount so fresh Compose databases are created by Flyway migrations.
- Set SQL logging defaults to off and cleaned generated files, Git metadata, and editor-specific files from the distribution.
- Reworked the README with setup, Docker/local runs, test setup, API reference, CSRF instructions, production guidance, and a manual verification checklist.

## Verification performed for this handoff

- Compiled `ApiDocsController.java` against lightweight Spring API stubs with Java 21 to check Java syntax.
- Executed the controller's OpenAPI map generation and parsed the generated JSON. The current API document is covered by `ApiDocsControllerTest`; the health diagnostics path is now documented as ADMIN-only.
- The previous package's Surefire reports recorded 22 tests with zero failures/errors. Those generated reports were removed; new security-hardening tests were added and still require a fresh local test run.
- Full Maven tests and Docker build were **not rerun**: Maven was not installed, the wrapper download failed in this environment, and Docker was unavailable. The new OpenAPI test therefore still needs to be run on a machine with Java 25 and Maven dependencies.

## Remaining verification before calling the deployment release-ready

1. Run `./mvnw test` (or `mvnw.cmd test`) with MySQL test database configured.
2. Run `docker compose up --build` using a populated local `.env`.
3. Manually exercise Admin, Organizer, and Attendee flows from the README checklist.
4. For production, configure HTTPS/reverse proxy, secrets, CORS, backups, monitoring, and access restrictions. Production deployment is not configured in this repository.


## Security and handoff cleanup in the final package

- Removed the local `.env` file from the package; only `.env.example` is included. `.gitignore` and `.dockerignore` exclude real environment files.
- Removed Maven-generated `target/` output from the package.
- Demo seeding now requires `APP_DEMO_SEED_ENABLED=true` and remains excluded from the `prod` profile.
- Public `/api/health` now returns only `UP` or `DOWN`; detailed JDBC and Servlet diagnostics moved to the ADMIN-only `/api/analytics/health/details`.
- Login-rate-limit buckets are periodically cleaned after the one-minute window; request correlation IDs are validated and endpoint metrics have a cardinality cap.
- Audit DAO operations now use `JdbcTemplate`, allowing audit inserts to participate in an active Spring transaction.
- User DTO passwords are write-only in JSON responses, and CSV exports neutralize spreadsheet formula prefixes.
- Documentation and examples consistently target Java 25 and include setup for both development and test databases.

The complete Maven test suite and Docker build still need to be run on a machine with JDK 25, dependencies available, and Docker Desktop. This package has been statically reviewed and cleaned, but is not represented as having passed those runtime checks here.
