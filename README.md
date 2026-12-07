# Petrol Pump Management System (PPMS)

A production-oriented petrol pump management platform: fuel inventory, tanks and
nozzles, sales and payments, suppliers and purchases, employees, attendance, leave,
complaints, expenses, and analytics.

The backend is written in **Core Java 21 with no Spring** — the HTTP server, routing,
middleware, dependency wiring, JDBC data access, and transactions are all implemented
by hand on top of the JDK. The goal is a real application *and* deep Core Java mastery.

## Tech stack

| Layer    | Technology |
|----------|------------|
| Backend  | Java 21, `jdk.httpserver`, JDBC, Jackson, HikariCP, Flyway, JJWT, jBCrypt, SLF4J + Logback |
| Database | PostgreSQL 16 |
| Frontend | Angular 20/21 (standalone), Angular Material, Tailwind CSS, RxJS, Signals, ECharts |
| Testing  | JUnit 5, Mockito, Angular testing utilities |
| Delivery | Docker, Docker Compose, Nginx |

## Repository layout

```text
petrol-pump-management-system/
├── backend/                 Core Java REST API (Maven)
│   ├── pom.xml
│   ├── .env.example
│   └── src/
│       ├── main/java/com/petrolpump/   layered packages (config, server, controller, service, ...)
│       ├── main/resources/             application.properties, logback.xml
│       └── test/                       JUnit 5 tests and fixtures
├── frontend/                Angular client (planned from Phase 21)
├── docs/                    architecture, database, API, Core Java reference
├── DEVELOPMENT_PLAN.md      phase roadmap and acceptance criteria
├── PROGRESS.md              what is done, phase by phase
└── CHANGELOG.md
```

## Current status (through Phase 13)

Backend implementation is complete through **Phase 13C** (`V1__baseline.sql` through `V15__customers_and_sales.sql`), with **963 tests total** (**885** local unit/controller/HTTP tests passing and **78** opt-in PostgreSQL integration tests skipped unless `PPMS_TEST_DB_URL` is set):

- **Foundation & security (Phases 1A–8B):** `jdk.httpserver`, declarative router & middleware chain, Jackson JSON envelopes, validator DSL, composition root, HikariCP + Flyway, JDBC template & transaction manager, BCrypt auth, JWT + HttpOnly refresh token rotation, fine-grained RBAC (`Permission` / `RolePermissions`), and user admin / audit logging.
- **Fuel & equipment (Phases 9–11D):** Fuel categories & price history (`fuel_categories`, `fuel_price_history`), underground tanks, dip-to-volume calibration charts & append-only stock ledger (`fuel_tanks`, `tank_calibrations`, `fuel_stock_transactions`), dispensers & nozzles (`dispensers`, `fuel_nozzles`), shift meter readings & discrepancy tracking (`shifts`, `nozzle_meter_readings`), and nozzle maintenance workflows (`nozzle_maintenance_logs`).
- **Purchasing (Phases 12A–12B):** Suppliers, multi-line purchase orders with batch SQL loading & lifecycle states (`suppliers`, `purchase_orders`, `purchase_order_items`), and atomic fuel delivery receipts with tank stock updates, `PURCHASE` ledger entries, and invoice payment settlement (`fuel_purchases`).
- **Sales & payments (Phases 13A–13C):** POS fuel sales with ascending `FuelTank` → `FuelNozzle` pessimistic row locking, server-snapshotted prices, polymorphic `CASH`/`UPI`/`CARD` split-payment strategies, `StringBuilder` 44-column receipts, daily fuel/payment summaries, `Idempotency-Key` replay protection, transient failure retries, one-way cancellations (`SALE_REVERSAL`), meter-reading sales reconciliation, and `CompletableFuture` concurrency tests (`customers`, `sales`, `sale_items`, `payments`).

Next up: **Phase 14 (Employees)** (`V16__employees.sql`, staff directory/history, and linking `sales.attendant_employee_id`).

## Prerequisites

- JDK 21 (Temurin or similar) — `java -version` must report 21
- Maven 3.9+
- Git
- Docker Desktop (or Docker Engine + Compose v2) for PostgreSQL 16 — or a local PostgreSQL 16
- From Phase 21: Node.js 20+ and Angular CLI

## Build and run (backend)

### 1. Start PostgreSQL

```bash
docker compose up -d          # from the repository root; creates databases ppms and ppms_test
docker compose ps             # wait until ppms-postgres is "healthy"
```

### 2. Build, test, run

The application needs the database password; there is no default in the code base.

Git Bash / Linux / macOS:

```bash
cd backend
mvn clean test                                   # unit tests: no database needed
export PPMS_DB_PASSWORD=ppms_dev_password
export PPMS_JWT_SECRET=$(openssl rand -base64 32)
mvn exec:java                                    # http://localhost:8080
```

Windows PowerShell:

```powershell
cd backend
mvn clean test
$env:PPMS_DB_PASSWORD = "ppms_dev_password"
$env:PPMS_JWT_SECRET = [Convert]::ToBase64String((1..32 | ForEach-Object { Get-Random -Maximum 256 }))
mvn exec:java
```

Create the first administrator by adding, before the first start:

```bash
export PPMS_BOOTSTRAP_ADMIN_USERNAME=owner PPMS_BOOTSTRAP_ADMIN_EMAIL=owner@example.in \
       PPMS_BOOTSTRAP_ADMIN_PASSWORD='choose a long passphrase' PPMS_BOOTSTRAP_ADMIN_FULL_NAME='Station Owner'
```

Try the authentication flow:

```bash
curl -s -X POST http://localhost:8080/api/v1/auth/register -H "Content-Type: application/json" \
     -d '{"username":"asha.k","email":"asha@example.in","password":"tanker arrives every tuesday","fullName":"Asha Kulkarni"}'
TOKEN=$(curl -s -X POST http://localhost:8080/api/v1/auth/login -H "Content-Type: application/json" \
     -d '{"identifier":"asha.k","password":"tanker arrives every tuesday"}' | sed 's/.*"accessToken":"\([^"]*\)".*/\1/')
curl -s http://localhost:8080/api/v1/auth/me -H "Authorization: Bearer $TOKEN"
```

On startup the application connects to PostgreSQL and applies Flyway migrations. If the database
is unreachable or the password is wrong it stops immediately with a message saying what to check.

### 3. Integration tests against PostgreSQL (optional)

```bash
PPMS_TEST_DB_URL=jdbc:postgresql://localhost:5432/ppms_test mvn test
```

```powershell
$env:PPMS_TEST_DB_URL = "jdbc:postgresql://localhost:5432/ppms_test"; mvn test
```

Without `PPMS_TEST_DB_URL` these tests are reported as skipped.

Check it is up:

```bash
curl http://localhost:8080/api/v1/health
```

```json
{"success":true,"message":"Service is healthy","data":{"status":"UP","application":"Petrol Pump Management System","version":"0.1.0","environment":"DEV","uptimeSeconds":12,"components":[{"name":"database","status":"UP","detail":"Connection valid"},{"name":"diskSpace","status":"UP","detail":"10208 MB free"}]},"timestamp":"2026-11-18T10:00:00+05:30"}
```

Stop with Ctrl+C: the shutdown hook lets in-flight requests finish before exiting.
On Windows PowerShell use `curl.exe` (plain `curl` is an alias for `Invoke-WebRequest`).

Windows PowerShell, overriding configuration through environment variables:

```powershell
cd backend
$env:PPMS_SERVER_PORT = "9090"
$env:PPMS_APP_ENVIRONMENT = "dev"
mvn exec:java
```

Git Bash / Linux / macOS:

```bash
PPMS_SERVER_PORT=9090 mvn exec:java
```

## Configuration

All supported keys are declared in `backend/src/main/resources/application.properties`.
Resolution order (later wins): properties file → `PPMS_*` environment variable → `-D` system property.

| Key | Env variable | Default | Purpose |
|-----|--------------|---------|---------|
| `app.environment` | `PPMS_APP_ENVIRONMENT` | `dev` | `dev`, `test` or `prod` |
| `app.time-zone` | `PPMS_APP_TIME_ZONE` | `Asia/Kolkata` | Business time zone for date filters (calendar days); data is stored in UTC |
| `server.host` | `PPMS_SERVER_HOST` | `0.0.0.0` | Bind address |
| `server.port` | `PPMS_SERVER_PORT` | `8080` | HTTP port (`0` = OS-assigned) |
| `server.executor` | `PPMS_SERVER_EXECUTOR` | `platform` | `platform` (bounded pool) or `virtual` (virtual threads) |
| `server.thread-pool-size` | `PPMS_SERVER_THREAD_POOL_SIZE` | `16` | Request worker threads (platform executor) |
| `server.queue-capacity` | `PPMS_SERVER_QUEUE_CAPACITY` | `100` | Requests queued before back-pressure (platform executor) |
| `server.backlog` | `PPMS_SERVER_BACKLOG` | `0` | Pending connection queue (0 = OS default) |
| `server.shutdown-grace-seconds` | `PPMS_SERVER_SHUTDOWN_GRACE_SECONDS` | `5` | Drain time on shutdown |
| `db.url` | `PPMS_DB_URL` | `jdbc:postgresql://localhost:5432/ppms` | PostgreSQL JDBC URL |
| `db.username` | `PPMS_DB_USERNAME` | `ppms` | Database user |
| `db.password` | `PPMS_DB_PASSWORD` | *(none — required)* | Database password |
| `db.pool.maximum-size` | `PPMS_DB_POOL_MAXIMUM_SIZE` | `10` | Max pooled connections (≤ thread pool size) |
| `db.pool.minimum-idle` | `PPMS_DB_POOL_MINIMUM_IDLE` | `2` | Idle connections kept open |
| `db.connection-timeout-ms` | `PPMS_DB_CONNECTION_TIMEOUT_MS` | `5000` | Wait for a free connection (250–60000) |
| `db.migrate-on-startup` | `PPMS_DB_MIGRATE_ON_STARTUP` | `true` | Apply Flyway migrations at startup |
| `security.jwt-secret` | `PPMS_JWT_SECRET` | *(none — required)* | Base64 of ≥ 32 random bytes (`openssl rand -base64 32`) |
| `security.bcrypt-cost` | `PPMS_SECURITY_BCRYPT_COST` | `12` | Password hashing work factor (≥ 10 in production) |
| `security.access-token-ttl-minutes` | `PPMS_SECURITY_ACCESS_TOKEN_TTL_MINUTES` | `15` | Access-token lifetime (1–60) |
| `security.login.max-failed-attempts` | `PPMS_SECURITY_LOGIN_MAX_FAILED_ATTEMPTS` | `5` | Wrong passwords before a temporary lock-out |
| `security.login.lockout-minutes` | `PPMS_SECURITY_LOGIN_LOCKOUT_MINUTES` | `15` | Lock-out duration |
| `security.refresh-token-ttl-days` | `PPMS_SECURITY_REFRESH_TOKEN_TTL_DAYS` | `7` | Session lifetime without activity (1–90) |
| `security.refresh-cookie-secure` | `PPMS_SECURITY_REFRESH_COOKIE_SECURE` | `true` | `Secure` cookie flag; set `false` only for `http://localhost` (refused in prod) |
| `security.password-reset.token-ttl-minutes` | `PPMS_SECURITY_PASSWORD_RESET_TOKEN_TTL_MINUTES` | `30` | Reset link lifetime (5–120) |
| `security.password-reset.url` | `PPMS_SECURITY_PASSWORD_RESET_URL` | `http://localhost:4200/reset-password` | Frontend reset page (https in prod) |
| `security.password-reset.notifier` | `PPMS_SECURITY_PASSWORD_RESET_NOTIFIER` | `disabled` | `disabled` or `log` (dev only: reset links in the log) |
| `bootstrap.admin.username`, `.email`, `.password`, `.full-name` | `PPMS_BOOTSTRAP_ADMIN_USERNAME`, `_EMAIL`, `_PASSWORD`, `_FULL_NAME` | *(empty)* | First SUPER_ADMIN, created at startup while no active one exists; all four or none; remove afterwards |
| `maintenance.token-cleanup-interval-minutes` | `PPMS_MAINTENANCE_TOKEN_CLEANUP_INTERVAL_MINUTES` | `60` | How often expired tokens are deleted |
| `cors.allowed-origins` | `PPMS_CORS_ALLOWED_ORIGINS` | `http://localhost:4200` | Comma-separated browser origins allowed to call the API |
| `cors.allow-credentials` | `PPMS_CORS_ALLOW_CREDENTIALS` | `true` | Allow cookies cross-origin (`*` origin then forbidden) |
| `cors.max-age-seconds` | `PPMS_CORS_MAX_AGE_SECONDS` | `3600` | Preflight cache duration |

Logging: `LOG_LEVEL` (default `INFO`) and `LOG_DIR` (default `logs`).
Secrets are never committed; see `backend/.env.example`.

## Documentation

- [Development plan](DEVELOPMENT_PLAN.md) and [progress](PROGRESS.md)
- [Architecture](docs/ARCHITECTURE.md) — system design, request lifecycle, auth flow, directory structure
- [Database design](docs/DATABASE_DESIGN.md) — ER diagrams, table catalogue, indexing, concurrency strategy
- [API documentation](docs/API_DOCUMENTATION.md) — conventions, envelopes, error codes, endpoint catalogue
- [Core Java concepts reference](docs/CORE_JAVA_CONCEPTS.md)
- [Executor comparison](docs/EXECUTOR_COMPARISON.md) — platform pool vs virtual threads, measured

## Commit convention

[Conventional Commits](https://www.conventionalcommits.org/): `feat(scope)`, `fix(scope)`,
`test(scope)`, `docs(scope)`, `refactor(scope)`, `build(scope)`, `chore`. One commit per
independently working functionality.
