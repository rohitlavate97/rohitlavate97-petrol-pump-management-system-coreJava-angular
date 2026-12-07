# Development Plan

The master prompt defines 28 phases. Large phases are split into sub-phases
(for example 7A / 7B / 7C) so every delivery is small enough to review, run and
commit with confidence. Original phase numbers are kept so the plan stays traceable
to the master prompt. **Each sub-phase is delivered as one zip and must pass its
acceptance criteria before the next one starts.** Sizes are re-checked before each
phase starts; a phase may be split further if it turns out bigger than expected.

## Roadmap

| # | Sub-phase | Scope | Key Core Java topics |
|---|-----------|-------|----------------------|
| 1A | Backend scaffold & configuration | Maven project, package layout, logging, layered config, bootstrap | Records, enums, immutability, Optional, try-with-resources, shutdown hooks, AtomicBoolean |
| 1B | Architecture & design docs | System architecture, request lifecycle, ER diagram, API conventions | Design reasoning, normalization |
| 2 | Core Java HTTP server | `HttpServer` bootstrap, thread pool executor, health endpoint, graceful shutdown | `ExecutorService`, `ThreadPoolExecutor`, Java NIO/IO streams |
| 3A | Routing | Router, route definitions, path/query parameters, HTTP methods | Collections, functional interfaces, regex, generics |
| 3B | Middleware & error handling | Middleware chain, CORS, request logging, centralized exception handling, status codes | Chain of responsibility, custom exceptions, polymorphism |
| 4A | JSON & DTOs | Jackson integration, request/response DTOs, generic `ApiResponse` envelope | Records, generics, wildcards |
| 4B | Validation | Reusable validators, field errors, 400/422 responses | `Predicate`, `Function`, streams, collectors |
| 5A | Application wiring | `ApplicationContext` composition root, `Controller` abstraction, service layer (health service + indicators), Mockito | SOLID, DI, composition, strategy pattern, test doubles |
| 5B | Domain & persistence abstractions | `BaseEntity`, generic `CrudRepository`, in-memory repository, `PageRequest`/`Sort` with whitelists, mappers | Generics, equals/hashCode contracts, `ConcurrentHashMap`, interfaces vs abstract classes |
| 6A | PostgreSQL setup | Docker Compose PostgreSQL, HikariCP pool, Flyway baseline migration, `DatabaseConfig` | Connection pooling, JDBC drivers |
| 6B | JDBC foundation | `JdbcTemplate`, row mappers, parameter binding, connection provider, SQL error translation | `PreparedStatement`, `ResultSet`, try-with-resources, SQLSTATE, batch |
| 6C | Transactions & paged queries | `TransactionManager` (thread-bound connection, nesting, isolation), paged SQL, JDBC executor benchmark | `ThreadLocal`, commit/rollback, isolation levels, virtual-thread pinning |
| 7A | Identity schema & passwords | V2 identity tables, `User` entity, `UserRepository`, BCrypt hashing, password policy | Salting/work factors, `EnumSet`, locale-safe strings, N+1 avoidance |
| 7B | Registration | `POST /auth/register`, request validation, friendly conflicts, end-to-end tests | Service orchestration, transactions, error mapping |
| 7C | Login | JWT config and `JwtService`, temporary lock-out (V3), `POST /auth/login` with equalized failures and hash upgrades | JWT/HMAC, atomic SQL updates, timing side channels |
| 7D | Authentication | Bearer-token middleware, public vs protected routes, principal in requests, `GET /auth/me` | Route metadata, request attributes |
| 7E | Sessions | Refresh tokens (hashed, HttpOnly cookie), rotation with reuse detection, refresh and logout | Opaque tokens, conditional updates, cookies vs XSS/CSRF |
| 7F | Passwords & cleanup | Password change, forgot/reset with one-time tokens, scheduled cleanup of expired tokens | `ScheduledExecutorService`, one-time tokens, enumeration-safe flows |
| 8A | Permissions & authorization | `Permission`, role mapping (V4 seed kept in sync), per-route permissions, authorization middleware, permissions in `/auth/me` | `EnumMap`/`EnumSet`, 401 vs 403, fail-closed ordering |
| 8B | User administration | First SUPER_ADMIN bootstrap, user list/search/view, role changes, lock/unlock/disable with self-protection rules | Paging, write skew and row locks, least privilege |
| 9 | Fuel categories | CRUD, activation, soft delete, price history | `BigDecimal`, `Comparator` |
| 10A | Fuel tanks | Tank CRUD, opening stock as the first ledger movement, thresholds, low-stock flag | Invariants in code and SQL, ledgers, `BigDecimal` division |
| 10B | Tank calibration | Dip-to-volume charts per tank, dip conversion with interpolation | `TreeMap` (`floorEntry`/`ceilingEntry`), linear interpolation |
| 10C | Stock movements | Adjustments with reasons, ledger listing by date range, low-stock list | Transactions, row locks, `PriorityQueue` |
| 11A | Dispensers | Dispenser CRUD, status with behaviour, soft delete | Enums with behaviour, `LocalDate`, unique-index races |
| 11B | Nozzles | Nozzles on dispensers, nozzle-tank association, status, tanks and dispensers in use | Associations, lock ordering |
| 11C | Meter readings | Shifts, opening/closing readings, dispensed quantity, gaps, corrections | `BigDecimal` arithmetic, Date/Time API |
| 11D | Nozzle maintenance | Maintenance records per nozzle, nozzle taken out of service while open, costs | State transitions, `Duration` |
| 12A | Suppliers & purchase orders | Supplier registration, POs and items | One-to-many persistence |
| 12B | Fuel purchases | Invoices, tax, receiving into tanks, payment status | Multi-table transactions |
| 13A | Sales recording | Price at transaction time, transactional stock deduction with row locking | `SELECT ... FOR UPDATE`, rollback |
| 13B | Payments & receipts | Cash/UPI/card, split payments, receipt generation | Polymorphism (payment strategies), `StringBuilder` |
| 13C | Cancellation & concurrency | Cancellation with audit trail, idempotency, concurrent sale tests | `CompletableFuture`, `CountDownLatch`, race conditions |
| 14 | Employees | Profile, contact, designation, salary, status, search, history | Streams, grouping, search filters |
| 15A | Shifts & check-in/out | Shifts, check-in, check-out | `LocalTime`, `ZonedDateTime` |
| 15B | Attendance rules & reports | Late/early detection, daily and monthly attendance | `Duration`, `Period`, collectors |
| 16A | Leave application | Leave types, balances, apply, overlap checks | `LocalDate` ranges |
| 16B | Leave workflow | Approve/reject, calendar, pending queue, notifications | Producer-consumer, `BlockingQueue` |
| 17 | Feedback & complaints | Ratings, complaint categories, assignment, resolution tracking | State transitions with enums |
| 18 | Expenses | Categories, records, approval, monthly totals | Grouping/partitioning |
| 19 | Dashboard & analytics | KPIs, fuel-wise sales, inventory, attendance, charts data | Parallel queries with `CompletableFuture` |
| 20A | Reports | Daily/weekly/monthly/annual, revenue, purchase, inventory, P&L | Aggregation SQL, streams |
| 20B | Exports | CSV and Excel export | Java I/O, NIO, streaming writes |
| 21 | Angular foundation | Workspace, Material + Tailwind, theming, core/shared structure | — |
| 22 | Angular auth & layouts | Login, token interceptor, guards, role-based layouts | — |
| 23A | Inventory screens | Fuel categories, tanks, dispensers & nozzles | — |
| 23B | Commercial screens | Suppliers, purchases, sales, payments | — |
| 23C | Workforce screens | Employees, attendance, leaves | — |
| 23D | Service & finance screens | Feedback, complaints, expenses, reports, dashboard | — |
| 24 | API integration polish | Error handling, loading/empty states, pagination, notifications | — |
| 25A | Backend test hardening | HTTP integration, DB integration, auth and concurrency tests | — |
| 25B | Frontend tests | Component, service, form, routing, auth tests | — |
| 26 | Security & optimization | Rate limiting, audit logging, security headers, indexing review | — |
| 27 | Docker & deployment | Dockerfiles, Compose, Nginx reverse proxy | — |
| 28 | Docs & final verification | API docs completion, Postman collection, deployment guide | — |

## Maven dependencies

Added to `pom.xml` only in the phase that first needs them; versions are centralized
as properties from day one.

| Dependency | Phase | Purpose |
|------------|-------|---------|
| `slf4j-api` | 1A | Logging facade; application code depends only on this API |
| `logback-classic` | 1A | Logging implementation (console + rolling file) |
| `junit-jupiter` (via `junit-bom`) | 1A | Unit and integration testing |
| `jackson-databind` + `jackson-datatype-jsr310` | 4A | JSON (de)serialization, Java Time support |
| `mockito-core` / `mockito-junit-jupiter` | 5 | Mocking collaborators in service tests |
| `postgresql` | 6A | JDBC driver |
| `HikariCP` | 6A | JDBC connection pooling |
| `flyway-core` + `flyway-database-postgresql` | 6A | Versioned schema migrations |
| `jjwt-api` / `jjwt-impl` / `jjwt-jackson` | 7B | Signing and verifying JWTs (no hand-rolled crypto) |
| `jbcrypt` | 7A | BCrypt password hashing |

Explicitly excluded: Spring (any module), Hibernate/JPA, Lombok.

## Phase 1A acceptance criteria

- [x] `mvn clean test` compiles with Java 21 and all tests pass
- [x] `mvn exec:java` starts, logs application name, version, environment and server config, and exits cleanly
- [x] Configuration resolves file → `PPMS_*` environment variable → `-D` system property
- [x] Invalid configuration (e.g. `PPMS_SERVER_PORT=99999`) aborts startup with a clear message and exit code 1
- [x] Logs go to console and `logs/ppms.log`; tests write no log files
- [x] No Spring, Lombok or ORM dependencies
- [x] Package layout matches the architecture, each package documented
- [x] Every commit is a single functionality authored by the placeholder identity

## Phase 1B acceptance criteria

- [x] System architecture documented with deployment views and layer rules
- [x] Rationale for `jdk.httpserver` over Spring Boot, mapped to the phases that rebuild each feature
- [x] Backend request lifecycle, exception-to-status mapping and threading model documented
- [x] Frontend–backend contract and authentication/token flow documented
- [x] Complete target directory structure
- [x] ER diagrams for every domain and a catalogue of all tables with constraints
- [x] Data type conventions, normalization decisions and indexing strategy
- [x] Concurrency strategy for inventory and the Flyway migration plan
- [x] API conventions (envelopes, status/error codes, pagination) and endpoint catalogue
- [x] Phase 2 acceptance criteria defined (below)

## Phase 2 acceptance criteria (Core Java HTTP server)

- [x] `mvn exec:java` starts an HTTP server on `server.host:server.port` using `ServerConfig`
- [x] Requests run on a bounded `ThreadPoolExecutor` sized by `server.thread-pool-size`, with named threads
- [x] `GET /api/v1/health` returns `200` with status, application name, version and uptime as JSON
- [x] Unknown paths return `404` with a JSON body
- [x] Ctrl+C / SIGTERM stops accepting connections, waits up to `server.shutdown-grace-seconds`, then exits
- [x] Integration tests start the server on port `0`, call it with `java.net.http.HttpClient`, and stop it
- [x] Virtual-thread executor compared with the platform pool and documented

## Phase 3A acceptance criteria (routing)

- [x] `Router` matches HTTP method + path template (`/api/v1/fuel-categories/{id}`) and extracts path parameters
- [x] Query parameters parsed and URL-decoded (UTF-8), including repeated keys (`sort=a,asc&sort=b,desc`)
- [x] `ServerRequest` / `ServerResponse` abstractions so handlers no longer touch `HttpExchange` directly
- [x] Unknown path → `404 ROUTE_NOT_FOUND`; known path, wrong method → `405` with an accurate `Allow` header
- [x] `HEAD` served automatically for `GET` routes; trailing-slash policy defined and tested
- [x] Duplicate or ambiguous route registrations rejected at startup
- [x] `RootHandler`'s exact-path map replaced by the router; health endpoint migrated
- [x] Unit tests for matching, parameters and edge cases; integration test through the real server

## Phase 3B acceptance criteria (middleware & error handling)

- [x] `Middleware` abstraction and chain: global filters run before routing, route middleware after
- [x] Request-context filter: accept or generate `X-Request-Id`, echo it in responses, put it in the logging MDC
- [x] Access logging moved into a filter with method, path, status, duration and request id
- [x] CORS middleware with a configurable origin allow-list; `OPTIONS` preflight answered with `204`; credentials never combined with `*`
- [x] `ApiException` hierarchy: not found, conflict, business rule, validation, unauthenticated, access denied
- [x] Central `ExceptionMapper` turning any exception into the documented status, error code and envelope
- [x] Security headers on every response (`X-Content-Type-Options`, `Cache-Control` for API responses)
- [x] Unit tests for chain ordering and short-circuiting, CORS rules and exception mapping; integration tests over HTTP

## Phase 4A acceptance criteria (JSON & DTOs)

- [x] Jackson (`jackson-databind` + `jackson-datatype-jsr310`) added; a single shared, preconfigured `ObjectMapper` (ISO-8601 dates, `BigDecimal` for decimals, fail on unknown properties, no nulls dropped silently)
- [x] `JsonCodec` wrapper (named to avoid clashing with Jackson's `JsonMapper`): parse request bodies into records; malformed JSON → `400 BAD_REQUEST` with a safe message; wrong `Content-Type` → `415 UNSUPPORTED_MEDIA_TYPE`
- [x] Generic response DTOs (`ApiResponse<T>`, `ErrorResponse`, `PageResponse<T>`) as records; the writer serializes them with Jackson
- [x] `JsonWriter` stopgap removed; health endpoint and error envelope produce identical JSON as before (contract tests)
- [x] Money/quantity round-trip test: `105.50` stays `BigDecimal("105.50")` end to end
- [x] Unit tests for (de)serialization edge cases; integration test posting JSON through the real server

## Phase 4B acceptance criteria (validation)

- [x] Reusable, composable validation rules (not blank, length, pattern, positive, range, scale, past/future date, enum membership) built from functional interfaces
- [x] A `Validator<T>` per request type collecting **all** field errors in one pass (not failing on the first)
- [x] `ValidationResult` → `ValidationException` → `422 VALIDATION_FAILED` with `fieldErrors` in the documented envelope
- [x] Nested and list validation with paths like `items[0].quantityLitres`
- [x] Domain-relevant rules ready for upcoming modules: fuel price (positive, max 2 decimals), litres (positive, max 3 decimals), codes (`^[A-Z0-9_]{2,20}$`), Indian phone numbers, GSTIN format
- [x] Rejected values for sensitive fields (passwords, tokens) are never echoed
- [x] Unit tests per rule and per validator; integration test of a 422 over HTTP

Phase 5 was split into 5A and 5B before starting, to keep each delivery reviewable.

## Phase 5A acceptance criteria (application wiring)

- [x] `ApplicationContext` composition root builds every component once, in dependency order, via constructor injection; `PetrolPumpApplication` only starts and stops it
- [x] Context owns closeable resources: closed in reverse order, idempotently, failures aggregated; a half-built context closes what it opened
- [x] Feature modules plug in through a `Controller` abstraction that registers its own routes
- [x] Service layer conventions demonstrated: `HealthService` interface + implementation, no HTTP types, injected `Clock`
- [x] Pluggable `HealthIndicator`s (strategy); disk-space indicator; health returns 503 when a component is DOWN
- [x] Mockito added; service and controller unit tests with mocks
- [x] SOLID, composition over inheritance and test-double choices documented in the Core Java reference

## Phase 5B acceptance criteria (domain & persistence abstractions)

- [x] `BaseEntity` (id, audit timestamps) with a documented `equals`/`hashCode` strategy for entities
- [x] Generic `CrudRepository<T, ID>` interface and a thread-safe in-memory implementation for tests
- [x] `PageRequest` / `Sort` parsed from `page`, `size`, `sort` query parameters with a per-resource sort-field whitelist (400 on unknown fields)
- [x] Entity ↔ DTO mapper convention with an example and tests
- [x] Unit tests including concurrent access to the in-memory repository

## Phase 6A acceptance criteria (PostgreSQL setup)

- [x] `docker-compose.yml` runs PostgreSQL 16 for development with a named volume and a health check
- [x] `DatabaseConfig` (URL, username, password, pool sizes, timeouts) from `db.*` properties / `PPMS_DB_*` env; password never logged
- [x] HikariCP `DataSource` created by the `ApplicationContext`, registered with `manage(...)` and closed on shutdown
- [x] Flyway migrates on startup; `V1__baseline.sql` creates required extensions (the `updated_at` trigger was dropped by design: timestamps come from the application `Clock`)
- [x] `DatabaseHealthIndicator` (validation query with timeout) added to `/api/v1/health`; DOWN → 503
- [x] Startup fails fast with a clear message when the database is unreachable or migrations fail
- [x] Integration tests against a real PostgreSQL, opt-in via `PPMS_TEST_DB_URL` and skipped otherwise; unit tests need no database

Phase 6 data access was split into 6B and 6C before starting 6B.

## Phase 6B acceptance criteria (JDBC foundation)

- [x] `JdbcTemplate`-style helper: query (list/optional/single value), update, insert returning the generated id, batch — all with `PreparedStatement` parameters and try-with-resources
- [x] `RowMapper<T>` functional interface; null-safe column helpers for `BigDecimal`, `LocalDate`, `LocalTime`, `Instant`/`TIMESTAMPTZ`, nullable `Long`/`Integer`, enums
- [x] Type-safe parameter binding; `double`/`float` rejected
- [x] `ConnectionProvider` abstraction so transactions (6C) can supply the thread's connection
- [x] SQL errors translated by SQLSTATE: unique → 409 `DUPLICATE_RESOURCE`, foreign key → 409 `RESOURCE_IN_USE`, check/exclusion → 409 `CONSTRAINT_VIOLATION`, transient → 503 with `Retry-After`, others → 500
- [x] Unit tests with mocked JDBC for every path (results, binding, release on success/failure, translation); opt-in PostgreSQL integration tests

## Phase 6C acceptance criteria (transactions & paged queries)

- [x] `TransactionManager`: `inTransaction(...)` binds one connection to the current thread (commit on success, rollback on any exception, restore auto-commit, always release), nested calls join the outer transaction, isolation level selectable
- [x] `JdbcTemplate` uses the transaction's connection when one is active (transaction-aware `ConnectionProvider`)
- [x] Paged queries: `LIMIT`/`OFFSET` from `PageRequest` with `ORDER BY` built only from `SortFields` columns plus an id tie-break, and `COUNT(*)`
- [x] Unit tests with mocked JDBC for commit, rollback, nesting and release; integration tests against PostgreSQL (opt-in) including rollback visibility and isolation
- [x] Executor comparison revisited with real JDBC (platform pool vs virtual threads, pinning check) — benchmark and prediction delivered; the measured numbers are recorded when run on a machine with PostgreSQL

Phase 7 was re-split before starting: 7A (identity schema & passwords), 7B (registration),
7C (login & JWT), 7D (token lifecycle).

## Phase 7A acceptance criteria (identity schema & passwords)

- [x] `V2__identity_and_access.sql`: users, roles, permissions, user_roles, role_permissions, refresh_tokens, password_reset_tokens, audit_logs, with keys, constraints and indexes; the five roles seeded
- [x] Case-insensitive unique usernames and e-mails (normalized on write, enforced by CHECK, partial unique indexes so soft-deleted accounts free their names)
- [x] Java enums kept in sync with the schema by a database-free test
- [x] `User` entity and `UserRepository` (JDBC without N+1 queries, plus an in-memory fake with the same uniqueness rules)
- [x] `PasswordHasher` with BCrypt (cost from configuration, minimum 10 in production; 72-byte limit handled by a SHA-256 pre-hash)
- [x] Password policy: length 12–128, not containing the username or e-mail, not in a common-password list
- [x] Unit tests for entity, hashing, policy and mapping; opt-in integration tests for the repository and migration

## Phase 7B acceptance criteria (registration)

- [x] `POST /api/v1/auth/register` creates a CUSTOMER account in one transaction
- [x] Request validation (username format, e-mail, full name, optional Indian mobile) plus the password policy, all reported together as 422 `fieldErrors`; the password is never echoed
- [x] Duplicate username or e-mail → 409 with a friendly message naming the field, both from the pre-check and from a concurrent insert hitting the unique index
- [x] 201 response with `Location` and the public profile only (no hash, no secret)
- [x] Registration is audited in `audit_logs` (no password data)
- [x] Service tests with the in-memory repository, controller tests, and an HTTP end-to-end test

Phase 7 was split again before 7C: 7C (login), 7D (authentication), 7E (token lifecycle).

## Phase 7C acceptance criteria (login)

- [x] `POST /api/v1/auth/login` with username or e-mail + password: 200 with a short-lived access token (JWT, HS256 via JJWT, 15 min) and the profile; one generic 401 `INVALID_CREDENTIALS` for every failure, with comparable timing via a dummy hash check
- [x] Failed attempts counted atomically; temporary lock-out after a configurable number of failures (V3 `locked_until`); locked/disabled accounts cannot log in
- [x] Password hashes upgraded on login when the configured cost increased
- [x] `JwtService`: issue and verify (issuer, audience, expiry with clock skew, required claims); key from `PPMS_JWT_SECRET` (≥ 256 bits), never logged; expired → `TOKEN_EXPIRED`
- [x] Logins audited (success and failure reasons, no secrets); unit, HTTP and opt-in PostgreSQL tests

## Phase 7D acceptance criteria (authentication)

- [x] Routes declare whether they are public; everything else requires `Authorization: Bearer <token>` (secure by default)
- [x] Authentication route middleware verifies the token and stores the `AuthenticatedUser` on the request; missing/invalid → 401 `UNAUTHENTICATED`, expired → 401 `TOKEN_EXPIRED`, both with `WWW-Authenticate: Bearer`
- [x] Handlers read the principal through one accessor that fails loudly if called on a public route
- [x] `GET /api/v1/auth/me` returns the current user's profile (fresh from the database; a deleted or disabled account is rejected)
- [x] Health, register and login are public; CORS preflights keep working without a token
- [x] Unit tests for the middleware and route metadata; HTTP tests for the protected-route flow; opt-in PostgreSQL test

Phase 7E was split before starting: 7E (sessions) and 7F (passwords & cleanup).

## Phase 7E acceptance criteria (sessions)

- [x] Refresh tokens: 256-bit random values, only their SHA-256 hash stored, 7-day lifetime, delivered as an `HttpOnly; Secure; SameSite=Strict` cookie scoped to `/api/v1/auth`
- [x] `POST /api/v1/auth/refresh` rotates the refresh token and issues a new access token; reuse of a rotated token revokes the whole token family (theft detection)
- [x] `POST /api/v1/auth/logout` revokes the session and clears the cookie (idempotent)
- [x] Refresh checks the account is still active, closing the stateless-token gap at each refresh
- [x] Everything audited without secrets; unit, HTTP and opt-in PostgreSQL tests (including concurrent refresh with the same token)

## Phase 7F acceptance criteria (passwords & cleanup)

- [x] `POST /api/v1/auth/password/change` (authenticated) verifies the current password, applies the policy, rejects reusing the current password, and revokes all of the user's sessions
- [x] `POST /api/v1/auth/password/forgot` always answers 200 (no account enumeration, comparable timing); for an active account it stores a hashed one-time token (30 min) and hands it to a pluggable notifier (logs a reset link in dev, refuses to start with the logging notifier in prod)
- [x] `POST /api/v1/auth/password/reset` consumes the token exactly once (conditional update), applies the policy, clears any lock-out and revokes all sessions
- [x] Expired and used tokens are deleted periodically by a `ScheduledExecutorService` started and stopped with the application
- [x] Everything audited without secrets; unit, HTTP and opt-in PostgreSQL tests

Phase 8 was split before starting: 8A (permissions & authorization) and 8B (user administration).

## Phase 8A acceptance criteria (permissions & authorization)

- [x] `Permission` enum (identity/admin permissions; modules add their own later) and `RolePermissions` mapping every role
- [x] `V4__seed_permissions.sql` mirrors the mapping; a database-free test checks every migration against the code, an opt-in test checks the seeded rows
- [x] Routes can require a permission (never on public routes); `AuthorizationMiddleware` answers 403 `ACCESS_DENIED`, runs after authentication and fails closed if misordered
- [x] `GET /auth/me` returns the user's current permissions
- [x] Unit, HTTP and opt-in PostgreSQL tests

## Phase 8B acceptance criteria (user administration)

- [x] First SUPER_ADMIN created safely at startup from `PPMS_BOOTSTRAP_ADMIN_*` settings only when no SUPER_ADMIN exists (password policy applied; ignored afterwards; never logged)
- [x] `GET /api/v1/users` (USER_READ): paged, sortable, filterable by role, status and a search term (username, e-mail, name)
- [x] `GET /api/v1/users/{id}` (USER_READ)
- [x] `PUT /api/v1/users/{id}/roles` (USER_MANAGE): ADMIN/SUPER_ADMIN changes need PRIVILEGED_ROLE_ASSIGN; at least one role
- [x] `PATCH /api/v1/users/{id}/status` (USER_MANAGE): ACTIVE/LOCKED/DISABLED; locking or disabling revokes the user's sessions
- [x] Self-protection: no one changes their own roles or status; the last active SUPER_ADMIN can't be demoted, locked or disabled (checked under a lock against races)
- [x] Every change audited with before/after; unit, HTTP and opt-in PostgreSQL tests

## Deferred items (tracked)

| Item | Originally | Now |
|------|-----------|-----|
| `POST /users` (create staff user) | Phase 8 catalogue | Phase 14 — onboarding an employee creates the staff account |
| `GET /roles`, `GET /permissions` | Phase 8 catalogue | Phase 23 — with the admin screens that display them |
| JDBC executor benchmark numbers | Phase 6C | First run on a machine with PostgreSQL |

## Phase 9 acceptance criteria (fuel categories)

- [x] `V5` fuel_categories (code, name, description, price per litre, active, soft delete) and append-only price history; permissions `FUEL_READ` / `FUEL_MANAGE` / `FUEL_PRICE_HISTORY_READ` seeded with the role mapping (sync test)
- [x] CRUD endpoints with validation, activation/deactivation, soft delete blocked while referenced (the reference checks themselves arrive with tanks in 10A and sales in 13A)
- [x] Price changes recorded in history (who, when, old → new, reason) atomically with the update, race-safe under a row lock
- [x] Unit, HTTP and opt-in PostgreSQL tests

Phase 10 was split before starting: 10A (tanks), 10B (calibration), 10C (stock movements).

## Phase 10A acceptance criteria (fuel tanks)

- [x] `V6` fuel_tanks (tank number, fuel category, capacity, current stock with `0 ≤ stock ≤ capacity`, minimum threshold, status, soft delete) and the stock ledger; `TANK_READ` / `TANK_MANAGE` seeded with the role mapping
- [x] Opening stock recorded as the first ledger movement in the same transaction
- [x] CRUD and status endpoints; a tank's fuel category must exist and be active; deleting a fuel category is refused while tanks hold it; non-empty tanks can't change fuel or be deleted; capacity can't drop below the stock
- [x] Low-stock flag and fill percentage in responses
- [x] Unit, HTTP and opt-in PostgreSQL tests

## Phase 10B acceptance criteria (tank calibration)

- [x] `V7` tank_calibrations (tank, dip in mm, volume in litres; unique per tank and dip; volume increasing with dip) and a `TANK_CALIBRATE` permission (SA, A, M)
- [x] `GET /fuel-tanks/{id}/calibration` and `PUT /fuel-tanks/{id}/calibration` (replace the whole chart atomically; strictly increasing dips and volumes; last volume ≤ capacity)
- [x] Dip-to-volume conversion with linear interpolation between chart points (`TreeMap.floorEntry`/`ceilingEntry`); dips outside the chart are refused
- [x] Unit, HTTP and opt-in PostgreSQL tests

## Phase 10C acceptance criteria (stock movements)

Refined before starting: adjustments are booked as a direction plus a positive quantity, the
date filter uses calendar days in a configurable business time zone, and the low-stock ranking
is relative to each tank's own threshold (sales-based "days of cover" needs Phase 13 data).

- [x] Business time zone `app.time-zone` (default `Asia/Kolkata`) drives the application clock; data stays in UTC
- [x] `V8` widens the ledger's movement types (`ADJUSTMENT_GAIN`, `ADJUSTMENT_LOSS`), adds a per-type sign check and a mandatory adjustment reason; `STOCK_ADJUST` (SA, A, M)
- [x] `POST /fuel-tanks/{id}/stock-adjustments`: locks the tank row, checks against the locked stock (`INSUFFICIENT_STOCK`, `CAPACITY_EXCEEDED`, `TANK_INACTIVE`), updates the tank and appends the ledger row in one transaction; audited with the balance before and after
- [x] `GET /fuel-tanks/{id}/stock-movements` with `from`/`to` days (inclusive, business zone) and `type`, paged, newest first (created time, then id); `GET .../stock-movements/{movementId}`
- [x] `GET /fuel-tanks/low-stock`: active tanks below their threshold, most urgent first, top-k with a bounded `PriorityQueue`; shortfall and refillable litres
- [x] Concurrent adjustments never lose an update and never overdraw (opt-in PostgreSQL tests); unit, controller and HTTP tests

## Phase 11A acceptance criteria (dispensers)

Refined before starting: Phase 11 (dispensers, nozzles, meter readings) is split into 11A
dispensers, 11B nozzles and 11C meter readings, each about the size of a 10x sub-phase and each
with its own migration.

- [x] `V9` dispensers (upper-case code and serial number, unique among live rows; name; make; installation date; status; soft delete) with `DISPENSER_READ` (SA, A, M), `DISPENSER_MANAGE` (SA, A) and `DISPENSER_STATUS` (SA, A, M)
- [x] `DispenserStatus` with behaviour: only `ACTIVE` dispenses; `INACTIVE` takes no new nozzles
- [x] `GET/POST /dispensers`, `GET/PUT/DELETE /dispensers/{id}`, `PATCH /dispensers/{id}/status`; search by status and code/name; installation date not in the future (business time zone); every change audited
- [x] Duplicate code or serial number is 409 from the pre-check and from the unique index under a race; deleting a dispenser with nozzles is blocked (check wired in 11B)
- [x] Unit, controller and HTTP tests; opt-in PostgreSQL tests including concurrent creates

## Phase 11B acceptance criteria (nozzles)

Refined before starting: nozzles reuse the dispenser permissions; an unknown tank is invalid input
(422) while an inactive one conflicts with its state (409); a nozzle must be out of service before
it is connected to another tank.

- [x] `V10` fuel_nozzles: one dispenser, a number 1–99 unique on it among live nozzles, exactly one tank, an opening totalizer reading and a current reading never below it
- [x] `/dispensers/{id}/nozzles` (list, fit) and `/nozzles` (search, get, update, status, delete), with `DISPENSER_READ`/`MANAGE`/`STATUS`
- [x] Fitting needs a dispenser that takes nozzles and a tank that may feed one; moving tanks needs the nozzle out of service; `NozzleStatus` and `TankStatus` carry these rules
- [x] `canDispense` = nozzle, dispenser and tank in service; the nozzle shows the tank's fuel and a label (`D1-N2`)
- [x] Tanks feeding live nozzles can't be deleted or change fuel; dispensers with live nozzles can't be deleted
- [x] One lock order (dispenser, tank, nozzle); opt-in PostgreSQL races (fit vs delete tank) and a no-deadlock test; unit, controller and HTTP tests

## Phase 11C acceptance criteria (meter readings)

Refined before starting: maintenance records move to a new sub-phase 11D (11C alone is the size of
a 10x sub-phase); a discrepancy before sales exist is an *opening gap* (the meter moved between
readings with nothing recorded); readings are corrected, never deleted.

- [x] `V11`: shifts (seeded; generated `crosses_midnight`), nozzle meter readings (previous ≤ opening ≤ closing, generated gap and dispensed columns, one reading per nozzle/day/shift, one open reading per nozzle), `METER_READING_RECORD`/`READ` (all staff), `_REVIEW` (SA, A, M); employees also get `DISPENSER_READ`
- [x] Opening and closing move the nozzle's totalizer under its row lock; dispensed = closing − opening, exact
- [x] The business day of the running shift by default (night shift past midnight → the day it began); no recording before a shift's grace window
- [x] Managers correct only a nozzle's latest reading, with a reason, audited before/after; the meter follows
- [x] An open reading pins the nozzle (no removal, no tank change)
- [x] Lists by nozzle, shift, days and status; discrepancy report of opening gaps (sales mismatches join in 13A)
- [x] Unit, controller and HTTP tests; opt-in PostgreSQL tests (generated columns, constraints, concurrent opens)

## Phase 11D acceptance criteria (nozzle maintenance)

Refined before starting: `MaintenanceStatus` (`IN_PROGRESS` → `COMPLETED` | `CANCELLED`) enforces
one-way transitions; at most one `IN_PROGRESS` log per nozzle (partial unique index); reuses
`DISPENSER_READ` (reads) and `DISPENSER_STATUS` (start/complete/cancel).

- [x] `V12` nozzle maintenance logs: type (`CALIBRATION`/`CLEANING`/`INSPECTION`/`PREVENTIVE`/`REPAIR`/`REPLACEMENT`), description, status, started/completed/cancelled times, cost (`NUMERIC(12,2)` ≥ 0), performer (`performed_by`), actor user ids (`started_by`/`completed_by`/`cancelled_by`), partial unique index `nozzle_maintenance_logs_one_open`
- [x] Starting maintenance takes the nozzle to `MAINTENANCE` (refused while a meter reading is open: 409 `READING_OPEN`, or maintenance is already open: 409 `MAINTENANCE_ALREADY_OPEN`); completing or cancelling may return it to `ACTIVE` (`returnToService`, default `true`)
- [x] Open maintenance guards the nozzle (`DELETE /nozzles/{id}` and `PATCH /nozzles/{id}/status` return 409 `MAINTENANCE_OPEN` while `IN_PROGRESS`; tank re-plumbing remains allowed)
- [x] Maintenance history per nozzle (`GET /nozzles/{id}/maintenance`) and across nozzles (`GET /nozzle-maintenance`) by date range, dispenser, type and status; duration (`Duration`) and cost summaries per nozzle (`GET /nozzles/{id}/maintenance/summary`) and across nozzles (`GET /nozzle-maintenance/summary`)
- [x] Unit, controller, HTTP and opt-in PostgreSQL tests (constraints, concurrent starts, SQL duration/cost aggregates, reading/nozzle guards)

## Phase 12A acceptance criteria (suppliers & purchase orders)

Refined before starting: `V13` covers suppliers, purchase orders and items (`V14` takes fuel
purchases in 12B); permissions `SUPPLIER_READ`, `SUPPLIER_MANAGE`, `PURCHASE_READ` and
`PURCHASE_ORDER_MANAGE` granted to `SUPER_ADMIN`, `ADMIN` and `MANAGER`.

- [x] `V13` suppliers (upper-case code and GSTIN unique among live rows, lower-case email, Indian mobile/GSTIN validation, `ACTIVE`/`INACTIVE` status, soft delete) and `purchase_orders` / `purchase_order_items` (sequence-backed PO numbers when omitted, unique fuel category per order, `taxable + tax = total` checks)
- [x] One-to-many JDBC persistence (`batchUpdate` inserts, batched `IN (...)` page item loading and `findByIdsIncludingDeleted` supplier lookups without N+1 queries)
- [x] Exact `BigDecimal` line and header arithmetic (3-decimal litres, 2-decimal prices/tax rates, `HALF_UP` tax rounding, derived order totals)
- [x] `PurchaseOrderStatus` lifecycle (`DRAFT` editable → `SUBMITTED` | `CANCELLED`, `SUBMITTED` → `CANCELLED` with mandatory reason); deleting a supplier with open orders returns `409 RESOURCE_IN_USE` under the supplier lock
- [x] Unit, controller, HTTP and opt-in PostgreSQL tests (constraints, concurrent supplier registration, PO-create vs supplier-delete lock serialization)

## Phase 12B acceptance criteria (fuel purchases)

Refined before starting: PO receipt progress derives from `SUM(quantity_litres)` in `fuel_purchases`
per fuel category under the `purchase_orders ... FOR UPDATE` lock (no mutable received column on
`purchase_order_items`); `PURCHASE_RECEIVE` goes to `SUPER_ADMIN`, `ADMIN` and `MANAGER`, while
`PURCHASE_PAYMENT_MANAGE` goes to `SUPER_ADMIN` and `ADMIN`.

- [x] `V14` `fuel_purchases` table (supplier invoice unique per supplier, 3-decimal quantity, 2-decimal price/tax/totals, `PaymentStatus` ∈ {`UNPAID`, `PARTIALLY_PAID`, `PAID`} with `paid_amount` consistency check), `fuel_stock_transactions` widened with `PURCHASE` and paired `reference_type`/`reference_id`, plus `PURCHASE_RECEIVE` and `PURCHASE_PAYMENT_MANAGE` permissions
- [x] Multi-table atomic `POST /fuel-purchases` delivery transaction under global lock order `Supplier → PurchaseOrder (optional) → FuelTank → FuelPurchase / ledger`, validating supplier, PO state/fuel/remaining quantity (`PARTIALLY_RECEIVED` → `RECEIVED`), tank compatibility/status/capacity (`CAPACITY_EXCEEDED`), and appending a linked `PURCHASE` ledger entry
- [x] `GET /fuel-purchases` (filterable by supplier, PO, fuel category, tank, payment status, invoice date range, invoice number term) and `GET /fuel-purchases/{id}` (`PURCHASE_READ`)
- [x] `PATCH /fuel-purchases/{id}/payment-status` (`PURCHASE_PAYMENT_MANAGE`, `ADMIN`+) enforcing `PaymentStatus` transitions (`UNPAID → PARTIALLY_PAID | PAID`, `PARTIALLY_PAID → PAID`, settled `PAID` locked against downgrade) and recording audit events
- [x] Unit, controller, HTTP and opt-in PostgreSQL tests (multi-table delivery & PO completion, V14 SQL constraints, transaction rollback when ledger write fails, concurrent deliveries serialized on tank capacity and PO limits)

## Phase 13A–13C acceptance criteria (sales, payments, receipts, cancellation & concurrency)

Refined before starting: permissions `SALE_RECORD` & `SALE_READ` go to `SUPER_ADMIN`, `ADMIN`,
`MANAGER`, and `EMPLOYEE` (attendants scoped to own sales via `created_by`), while `SALE_READ_ALL`
and `SALE_CANCEL` go to `SUPER_ADMIN`, `ADMIN`, and `MANAGER`; ledger `StockMovementType` widens
with both `SALE` (< 0) and `SALE_REVERSAL` (> 0); `V15` adds nullable `sales.attendant_employee_id`
whose FK arrives with `V16__employees.sql`.

- [x] `V15` `customers`, `sales` (`sale_number_seq`, unique partial `idempotency_key` + `request_hash`, `business_date`, `shift_id`, `SaleStatus` ∈ {`COMPLETED`, `CANCELLED`}), `sale_items` (server-snapshotted `unit_price`, unique nozzle per sale), `payments` (`PaymentMethod` ∈ {`CASH`, `UPI`, `CARD`}), widened `fuel_stock_transactions` (`SALE`/`SALE_REVERSAL`), and `SALE_RECORD`/`SALE_READ`/`SALE_READ_ALL`/`SALE_CANCEL` permissions
- [x] Transactional `POST /sales` locking `FuelTank`s then `FuelNozzle`s in ascending ID order (`TreeSet`), verifying dispenser/nozzle/tank/category status and stock (`409 INSUFFICIENT_STOCK`), computing totals from transaction-time prices (`FuelCategoryRepository.isInUse` blocks deleting sold categories), deducting tank stock, appending `SALE` ledger entries, and updating meter-reading discrepancy reconciliation (`recordedSalesLitres`, `salesVarianceLitres`)
- [x] Polymorphic `PaymentStrategy` (`CashPaymentStrategy`, `UpiPaymentStrategy`, `CardPaymentStrategy` in `EnumMap`), split-payment verification (`422 PAYMENT_MISMATCH`), `StringBuilder`-formatted printable receipts (`GET /sales/{id}/receipt`), and SQL daily summary by fuel & tender (`GET /sales/daily-summary?date=`)
- [x] Idempotent replay (`200 OK` on matching `(Idempotency-Key, requestHash)`, `409 IDEMPOTENCY_KEY_REUSE` on mismatch), bounded automatic retry on `TransientDataAccessException`, and one-way cancellation (`POST /sales/{id}/cancel`) reversing stock (`SALE_REVERSAL`) with audit logs
- [x] Unit, controller, HTTP, and opt-in PostgreSQL tests including 12 concurrent `CompletableFuture` + `CountDownLatch` stock-contention threads, reverse multi-tank deadlock avoidance, and 8-thread concurrent `Idempotency-Key` race tests

## Workflow per task

1. Implement one functionality with its tests.
2. Verify compilation and run tests.
3. Review the diff.
4. Commit with a Conventional Commit message.
5. Update `PROGRESS.md` and `CHANGELOG.md` at the end of the sub-phase.
