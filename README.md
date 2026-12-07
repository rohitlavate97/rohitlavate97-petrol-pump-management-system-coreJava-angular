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
├── frontend/                Angular client (from Phase 21)
├── docs/                    architecture, database, API, Core Java reference
├── DEVELOPMENT_PLAN.md      phase roadmap and acceptance criteria
├── PROGRESS.md              what is done, phase by phase
└── CHANGELOG.md
```

## Prerequisites

- JDK 21 (Temurin or similar) — `java -version` must report 21
- Maven 3.9+
- Git
- From Phase 6: PostgreSQL 16 (or Docker)
- From Phase 21: Node.js 20+ and Angular CLI

## Build and run (backend)

```bash
cd backend
mvn clean test        # compile and run unit tests
mvn exec:java         # start the application
```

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
| `server.host` | `PPMS_SERVER_HOST` | `0.0.0.0` | Bind address |
| `server.port` | `PPMS_SERVER_PORT` | `8080` | HTTP port (`0` = OS-assigned) |
| `server.thread-pool-size` | `PPMS_SERVER_THREAD_POOL_SIZE` | `16` | Request worker threads |
| `server.backlog` | `PPMS_SERVER_BACKLOG` | `0` | Pending connection queue (0 = OS default) |
| `server.shutdown-grace-seconds` | `PPMS_SERVER_SHUTDOWN_GRACE_SECONDS` | `5` | Drain time on shutdown |

Logging: `LOG_LEVEL` (default `INFO`) and `LOG_DIR` (default `logs`).
Secrets are never committed; see `backend/.env.example`.

## Documentation

- [Development plan](DEVELOPMENT_PLAN.md) and [progress](PROGRESS.md)
- [Architecture](docs/ARCHITECTURE.md) — system design, request lifecycle, auth flow, directory structure
- [Database design](docs/DATABASE_DESIGN.md) — ER diagrams, table catalogue, indexing, concurrency strategy
- [API documentation](docs/API_DOCUMENTATION.md) — conventions, envelopes, error codes, endpoint catalogue
- [Core Java concepts reference](docs/CORE_JAVA_CONCEPTS.md)

## Commit convention

[Conventional Commits](https://www.conventionalcommits.org/): `feat(scope)`, `fix(scope)`,
`test(scope)`, `docs(scope)`, `refactor(scope)`, `build(scope)`, `chore`. One commit per
independently working functionality.

## Replacing the placeholder commit author

Commits are authored as `DEV_USER <dev.user@example.com>`. To take ownership:

**Option A — keep original commit dates (recommended).** Requires
[git-filter-repo](https://github.com/newren/git-filter-repo) (`pip install git-filter-repo`).
Create a file `my-mailmap.txt` **outside** the repository containing:

```text
Your Name <you@example.com> DEV_USER <dev.user@example.com>
```

then run inside the repository:

```bash
git filter-repo --mailmap ../my-mailmap.txt
```

**Option B — built-in Git only (resets dates to now):**

```bash
git config user.name "Your Name"
git config user.email "you@example.com"
git rebase -r --root --exec "git commit --amend --no-edit --reset-author"
```

Do this before pushing to GitHub, then add your remote and push.
