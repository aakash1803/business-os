# Business OS Backend

Java 21 / Spring Boot 3 modular monolith backend built with Maven, using AWS Cognito OAuth 2.0 Authorization Code + PKCE (`S256`) with confidential client authentication (`client_secret_basic`) and server-side `HttpSession` BFF cookies.

## Prerequisites

- **Java**: JDK 21. `JAVA_HOME` must point to it, or Maven fails with "release version 21 not supported" (check with `mvn -v`).
- **Maven**: 3.9+
- **Docker**: Docker Engine and Docker Compose v2 (for local PostgreSQL)

## 1. Start PostgreSQL

From the `infrastructure/` directory, start the PostgreSQL container:

```bash
cd ../infrastructure
docker compose up -d
```

Wait until the database health check reports `healthy`:

```bash
docker compose ps
```

Default local database settings (override via environment variables as needed):
- `SPRING_DATASOURCE_URL` (default: `jdbc:postgresql://localhost:5433/business_os`)
- `SPRING_DATASOURCE_USERNAME` (default: `business_os`)
- `SPRING_DATASOURCE_PASSWORD` (default: `business_os`)

## 2. Configure Cognito Environment Variables

`COGNITO_CLIENT_SECRET` has no default and must be set in your environment before starting the backend:

```bash
export COGNITO_CLIENT_SECRET="<your-cognito-app-client-secret>"
```

Other Cognito/CORS variables have local defaults in `application-local.yml` and are required in production via `application.yml`:
- `COGNITO_CLIENT_ID`
- `COGNITO_ISSUER_URI`
- `COGNITO_DOMAIN`
- `COGNITO_LOGOUT_URI`
- `FRONTEND_ORIGIN` (CORS origin without trailing slash, e.g. `http://localhost:9121`)
- `FRONTEND_URL` (post-login redirect URL, e.g. `http://localhost:9121/`)
- `SESSION_COOKIE_SECURE` (`false` in local HTTP, `true` in production HTTPS)

## 3. Run Tests

Run the test suite independently from the `backend/` directory (OAuth2 is stubbed offline). Docker must be running: integration tests start their own temporary PostgreSQL container and never touch the development database.

```bash
mvn test
```

## 4. Run Spring Boot

Start the application using the `local` profile:

```bash
mvn spring-boot:run -Dspring-boot.run.profiles=local
```

Or build the executable JAR and run it:

```bash
mvn clean package
java -jar target/business-os-backend-0.1.0-SNAPSHOT.jar --spring.profiles.active=local
```

## 5. Auth & Health Endpoints

- `GET /actuator/health` — Public health endpoint
- `GET /oauth2/authorization/cognito` — Initiates Cognito login (Authorization Code + PKCE `S256`)
- `GET /login/oauth2/code/cognito` — Default Spring Security OAuth2 callback
- `GET /api/auth/csrf` — Materializes the `XSRF-TOKEN` cookie for SPA requests
- `GET /api/auth/me` — Returns current authenticated user claims (`401` if unauthenticated)
- `POST /api/auth/logout` — Requires CSRF token; invalidates session, clears `JSESSIONID`, and returns Cognito `logoutUrl`

## Uploaded documents

Aadhaar copies and NDAs are kept in a private S3 bucket. Set `FILE_BUCKET`, `AWS_REGION` and AWS
credentials. The `local` profile instead writes them to `~/.business-os/files`.

## Demo data (local only)

With the database running:

```powershell
cd demo
.\generate-demo-data.ps1                          # asks you to type DELETE first
.\generate-demo-data.ps1 -OwnerEmail you@example.com
```

It **deletes every business** in the local database and creates "BrightReach Media (Demo)" with
2 managers and 10 employees, today's tasks, leads, calls, sales and attendance. Your sign-in is
kept and becomes the owner (sign in to the app once before the first run). There is no backup and
no undo. The demo staff cannot
sign in. It refuses to run anywhere but the local Docker database. Run it again on another day to
get tasks dated that day.

To empty the local database again (same safety checks, no undo; your sign-in is kept):

```powershell
cd demo
.\clean-data.ps1                                       # asks you to type DELETE first
```
