# Changelog

All notable changes to this project are documented here.
Format: [Keep a Changelog](https://keepachangelog.com/en/1.1.0/); versioning: [SemVer](https://semver.org/).

## [Unreleased]

### Added — Phases 13A–13C: sales, payments, receipts, cancellation & concurrency
- `V15__customers_and_sales.sql`: `customers` (Indian mobile uniqueness, lower-case email, upper-case vehicle number), `sales` (`sale_number_seq`, partial unique `idempotency_key` paired with `request_hash`, `business_date`, `shift_id`, `SaleStatus` ∈ {`COMPLETED`, `CANCELLED`}), `sale_items` (transaction-time `unit_price`, unique nozzle per sale), `payments` (`PaymentMethod` ∈ {`CASH`, `UPI`, `CARD`}), and permissions `SALE_RECORD`, `SALE_READ` (SA, A, M, E), `SALE_READ_ALL`, `SALE_CANCEL` (SA, A, M).
- Transactional POS sales (`POST /sales`) with ascending `FuelTank` → `FuelNozzle` pessimistic row locking (`INSUFFICIENT_STOCK`, `NOZZLE_NOT_IN_SERVICE`, `FUEL_CATEGORY_INACTIVE`), automatic `SALE` stock ledger movements, inline/existing customer lookup, `SALE_RECORDED` audit logs, and scoped search/view (`GET /sales`, `GET /sales/{id}`).
- Polymorphic `PaymentStrategy` registry (`CASH`, `UPI`, `CARD`), split-payment exact-total checks (`422 PAYMENT_MISMATCH`), `StringBuilder`-formatted printable receipts (`GET /sales/{id}/receipt`), and SQL daily summaries (`GET /sales/daily-summary?date=`).
- Idempotency replay (`200 OK` on identical `Idempotency-Key` + `requestHash`, `409 IDEMPOTENCY_KEY_REUSE` on mismatch), bounded automatic retries on `TransientDataAccessException`, and one-way sale cancellation (`POST /sales/{id}/cancel`) reversing tank stock (`SALE_REVERSAL`) with audit logging.
- Meter-reading discrepancy reconciliation comparing shift `dispensed_litres` against completed sales (`recordedSalesLitres`, `salesVarianceLitres`) and delete protection for fuel categories referenced by `sale_items`.
- 18 new unit/controller/HTTP tests (885 executed, 963 total) and 4 more opt-in PostgreSQL tests (78 total, including 12-thread `CompletableFuture` + `CountDownLatch` stock contention).

### Changed
- Widened `fuel_stock_transactions` with `SALE` (< 0) and `SALE_REVERSAL` (> 0) movement types in `StockMovementType` and SQL CHECK constraints.

### Added — Phase 12B: fuel purchases
- `V14__fuel_purchases.sql`: `fuel_purchases` table (per-supplier unique upper-case `invoice_number`, 3-decimal quantity, 2-decimal price/tax/totals, `PaymentStatus` ∈ {`UNPAID`, `PARTIALLY_PAID`, `PAID`} with paid-amount consistency checks), `PURCHASE_RECEIVE` (SA, A, M) and `PURCHASE_PAYMENT_MANAGE` (SA, A).
- Transactional delivery receiving under `/api/v1/fuel-purchases` (`POST /fuel-purchases`, `GET /fuel-purchases`, `GET /fuel-purchases/{id}`): locks `Supplier -> PurchaseOrder (optional) -> FuelTank`, validates tank capacity and remaining PO quantities, saves the invoice, increments tank stock, appends a linked `PURCHASE` ledger entry, and advances linked POs through `PARTIALLY_RECEIVED` → `RECEIVED`.
- Supplier payment management (`PATCH /fuel-purchases/{id}/payment-status` under `PURCHASE_PAYMENT_MANAGE`) with `PaymentStatus` transition guards (`PAID` locked against downgrade) and audit events (`FUEL_PURCHASE_RECEIVED`, `FUEL_PURCHASE_PAYMENT_UPDATED`).
- 15 new unit/controller/HTTP tests (867 executed, 941 total) and 3 more opt-in PostgreSQL tests (74 total).

### Changed
- Widened `fuel_stock_transactions` with optional paired `reference_type`/`reference_id` columns and added `PURCHASE` to `StockMovementType` and ledger SQL CHECK constraints.

### Added — Phase 12A: suppliers & purchase orders
- `V13__suppliers_and_purchase_orders.sql`: `suppliers` (upper-case code and optional GSTIN unique among live rows, lower-case email, Indian mobile/GSTIN rules, soft delete), `purchase_orders`, `purchase_order_items`, `purchase_order_number_seq`, and `SUPPLIER_READ`, `SUPPLIER_MANAGE`, `PURCHASE_READ`, `PURCHASE_ORDER_MANAGE` (SA, A, M).
- Supplier CRUD, status (`ACTIVE`/`INACTIVE`) and soft-delete guard (`409 RESOURCE_IN_USE` while open POs reference the supplier) under `/api/v1/suppliers`.
- One-to-many purchase order lifecycle under `/api/v1/purchase-orders` (`DRAFT` creation/editing with nested item validation and automatic tax/total calculation, `SUBMITTED` and `CANCELLED` transitions with reason, batch item loading without N+1 queries).
- 24 new unit/controller/HTTP tests (852 executed, 923 total) and 4 more opt-in PostgreSQL tests (71 total).

### Added — Phase 11D: nozzle maintenance
- `V12__nozzle_maintenance.sql`: `nozzle_maintenance_logs` with `MaintenanceType` (`CALIBRATION`, `CLEANING`, `INSPECTION`, `PREVENTIVE`, `REPAIR`, `REPLACEMENT`), one-way `MaintenanceStatus` (`IN_PROGRESS` → `COMPLETED` | `CANCELLED`), `cost NUMERIC(12,2) >= 0`, and partial unique index `nozzle_maintenance_logs_one_open`.
- Nozzle maintenance lifecycle under `DISPENSER_STATUS` and `DISPENSER_READ`: `POST /nozzles/{id}/maintenance` (takes nozzle out of service; refused on `READING_OPEN` or `MAINTENANCE_ALREADY_OPEN`), `POST /nozzle-maintenance/{id}/complete` (computes `Duration` and returns nozzle to `ACTIVE` by default), and `POST /nozzle-maintenance/{id}/cancel`.
- Per-nozzle and cross-nozzle history (`GET /nozzles/{id}/maintenance`, `GET /nozzle-maintenance`) and aggregated duration/cost summaries (`GET /nozzles/{id}/maintenance/summary`, `GET /nozzle-maintenance/summary`).
- 23 new unit/controller/HTTP tests (828 executed, 895 total) and 4 more opt-in PostgreSQL tests (67 total).

### Changed
- Nozzles with an `IN_PROGRESS` maintenance log cannot be deleted or have their status changed behind maintenance's back (409 `MAINTENANCE_OPEN`); tank re-plumbing stays allowed.

### Added — Phase 11C: meter readings
- `V11__meter_readings.sql`: shifts (Morning, Evening, Night) and nozzle meter readings with generated opening-gap and dispensed columns; `METER_READING_RECORD`, `_READ` (all staff) and `_REVIEW` (SA, A, M).
- Open and close a shift's reading per nozzle (`POST /nozzles/{id}/meter-readings`, `POST /meter-readings/{id}/close`); the nozzle's totalizer follows; dispensed quantity exact.
- Manager corrections of a nozzle's latest reading with a reason (`PATCH /meter-readings/{id}`); reading lists and the opening-gap discrepancy report; `GET /shifts`.
- 38 new unit tests (805 total) and 5 more opt-in PostgreSQL tests (63 total).

### Changed
- Employees gain `DISPENSER_READ` (attendants see the nozzles they read).
- A nozzle with an open meter reading can't be removed or moved to another tank (409 `READING_OPEN`).
- Phase 11 split again: nozzle maintenance is Phase 11D; planned migrations from V12 renumbered.

### Added — Phase 11B: nozzles
- `V10__fuel_nozzles.sql`: nozzles on dispensers, each drawing from one tank, number unique per dispenser, opening and current totalizer readings.
- `/api/v1/dispensers/{id}/nozzles` (list, fit) and `/api/v1/nozzles` (search, get, update, status, delete) under the dispenser permissions.
- `canDispense` and a `D1-N2` label on every nozzle; the fuel comes from the tank.
- 35 new unit tests (767 total) and 7 more opt-in PostgreSQL tests (58 total), including fit-vs-delete races and a no-deadlock run.

### Changed
- A tank feeding live nozzles can't be deleted or change its fuel; a dispenser with live nozzles can't be deleted (409 `RESOURCE_IN_USE`).
- `TankStatus` now says whether a tank dispenses and may feed a new nozzle.

### Fixed
- The migration-file test sorted file names as text (`V10__` before `V1__`); it now orders by version, as Flyway does.

### Added — Phase 11A: dispensers
- `V9__dispensers.sql`: dispensers (code and serial number unique among live rows, upper-case; status; soft delete); `DISPENSER_READ` (SA, A, M), `DISPENSER_MANAGE` (SA, A), `DISPENSER_STATUS` (SA, A, M).
- `/api/v1/dispensers`: list (status, code/name search, sort), create, get, update, status change, soft delete; all changes audited.
- `DispenserStatus` with behaviour (`canDispense`, `acceptsNewNozzles`).
- 36 new unit tests (732 total) and 5 more opt-in PostgreSQL tests (51 total), including concurrent creates of one code.

### Changed
- Phase 11 split into 11A dispensers, 11B nozzles and 11C meter readings; planned migrations from V10 renumbered.
- Managers gain `DISPENSER_READ` and `DISPENSER_STATUS`; admins all three dispenser permissions.

### Added — Phase 10C: stock movements
- `app.time-zone` (default `Asia/Kolkata`): the business time zone for calendar-date filters; data stays in UTC.
- `V8__stock_adjustments.sql`: `ADJUSTMENT_GAIN` / `ADJUSTMENT_LOSS` movement types, per-type sign check, mandatory adjustment reason, `STOCK_ADJUST` (SA, A, M).
- `POST /api/v1/fuel-tanks/{id}/stock-adjustments`: gains and losses under the tank row lock, ledger row in the same transaction, audited (`INSUFFICIENT_STOCK`, `CAPACITY_EXCEEDED`, `TANK_INACTIVE`).
- `GET /api/v1/fuel-tanks/{id}/stock-movements` (days `from`/`to`, `type`, paged, newest first) and `GET .../stock-movements/{movementId}`.
- `GET /api/v1/fuel-tanks/low-stock?limit=`: active tanks below their threshold, most urgent first (bounded `PriorityQueue`).
- 38 new unit tests (696 total) and 6 more opt-in PostgreSQL tests (46 total), including 200 concurrent adjustments.

### Changed
- The application clock runs in the business time zone instead of the JVM default zone.
- Planned migrations from V8 renumbered by one (V8 is now stock adjustments).
- Managers and admins gain `STOCK_ADJUST`.

### Fixed
- Ledger timestamps are truncated to microseconds, PostgreSQL's precision, so a reading just before midnight can't be stored in the next day.

### Added — Phase 10B: tank calibration
- `V7__tank_calibrations.sql` and `TANK_CALIBRATE` (SA, A, M).
- `GET/PUT /api/v1/fuel-tanks/{id}/calibration` (atomic, serialized replace) and `GET .../calibration/volume?dipMm=` (linear interpolation).
- `CalibrationChart` value object on a `TreeMap`.
- 19 new unit tests (658 total) and 2 more opt-in PostgreSQL tests (40 total).

### Changed
- Managers and admins gain `TANK_CALIBRATE`.

### Added — Phase 10A: fuel tanks
- `V6__fuel_tanks.sql`: fuel tanks with CHECK invariants (stock within capacity, threshold below capacity), the append-only stock ledger, `TANK_READ` / `TANK_MANAGE`.
- `/api/v1/fuel-tanks`: list/search, create (opening stock → ledger), get, update, status, soft delete.
- Fuel categories count as in use while live tanks hold them.
- `QueryParams` shared query-parameter parsing.
- 30 new unit tests (639 total) and 3 more opt-in PostgreSQL tests (38 total).

### Changed
- Roadmap: Phase 10 split into 10A, 10B, 10C (53 sub-phases); planned migrations from V7 renumbered.
- Managers and admins gain tank permissions.

### Added — Phase 9: fuel categories
- `V5__fuel_categories.sql`: fuel categories, append-only price history, `FUEL_READ` / `FUEL_MANAGE` / `FUEL_PRICE_HISTORY_READ`.
- `/api/v1/fuel-categories`: list/search, create, get, update, status, price (history, race-safe), price history, soft delete.
- `SqlLike` shared LIKE escaping.
- 24 new unit tests (609 total) and 2 more opt-in PostgreSQL tests (35 total).

### Changed
- Employees now hold `FUEL_READ`; managers hold `FUEL_READ` and `FUEL_PRICE_HISTORY_READ`.

### Added — Phase 8B: user administration
- `GET /api/v1/users` (search by role, status, term; paged), `GET /api/v1/users/{id}`, `PUT /api/v1/users/{id}/roles`, `PATCH /api/v1/users/{id}/status`.
- Rules: no self-modification, privileged accounts need `PRIVILEGED_ROLE_ASSIGN`, the last active SUPER_ADMIN is protected under a row lock, revoked rights end sessions immediately; all changes audited.
- First SUPER_ADMIN bootstrap from `PPMS_BOOTSTRAP_ADMIN_*` (also break-glass recovery).
- 28 new unit tests (585 total) and 2 more opt-in PostgreSQL tests (33 total).

### Changed
- `TestDatabases.healthy()` is now a proxy-based JDBC fake (one row of ones per query).
- `POST /users`, `GET /roles`, `GET /permissions` moved out of Phase 8 (see Deferred items).

### Added — Phase 8A: permissions & authorization
- `Permission` (`USER_READ`, `USER_MANAGE`, `PRIVILEGED_ROLE_ASSIGN`, `AUDIT_READ`) and `RolePermissions`; `V4__seed_permissions.sql` mirroring the mapping (sync-tested).
- Per-route permissions (`Router.Builder.get(path, permission, handler)` etc.) and `AuthorizationMiddleware` (`403 ACCESS_DENIED`).
- 17 new unit tests (557 total) and 1 more opt-in PostgreSQL test (31 total).

### Changed
- `GET /api/v1/auth/me` returns `{user, permissions}` instead of the bare profile.
- Roadmap: Phase 8 split into 8A and 8B (52 sub-phases).

### Added — Phase 7F: passwords & cleanup
- `POST /api/v1/auth/password/change` (authenticated; ends all sessions), `.../forgot` (always 200, enumeration-safe), `.../reset` (one-time 30-minute token; policy checked before the token is consumed; lifts lock-outs; ends all sessions).
- `PasswordResetTokenRepository`, `PasswordResetConfig` (`security.password-reset.*`), pluggable `PasswordResetNotifier` (`disabled` / `log`, the latter refused in production).
- `ScheduledTasks` and `TokenCleanupJob` (`maintenance.token-cleanup-interval-minutes`): guarded periodic tasks started with the application.
- 26 new unit tests (540 total) and 4 more opt-in PostgreSQL tests (30 total).

### Added — Phase 7E: sessions
- Refresh tokens: 256-bit opaque values, SHA-256 hashes stored, 7-day lifetime, `HttpOnly; Secure; SameSite=Strict` cookie on `/api/v1/auth`.
- `POST /api/v1/auth/refresh` (rotation; reuse of a rotated token revokes the whole family) and `POST /api/v1/auth/logout` (idempotent 204, clears the cookie); login now sets the cookie.
- Atomic single-use rotation (`UPDATE ... WHERE revoked_at IS NULL` in one transaction); account re-checked on every refresh.
- `ServerRequest.cookie`, `ResponseCookie`, `RefreshTokenConfig` (`security.refresh-token-ttl-days`, `security.refresh-cookie-secure`).
- 26 new unit tests (514 total) and 2 more opt-in PostgreSQL tests (26 total).

### Changed
- `LoginService.login` returns an `AuthSession` (body + refresh token); `RequestMetadata` carries the User-Agent.
- Roadmap: 7E split into 7E (sessions) and 7F (passwords & cleanup) — 51 sub-phases.

### Added — Phase 7D: authentication
- Routes are authenticated by default; `publicGet`/`publicPost` mark public ones (health, register, login).
- `AuthenticationMiddleware`: `Authorization: Bearer` verification, `401 UNAUTHENTICATED` / `TOKEN_EXPIRED` with `WWW-Authenticate`; `Controller.principalOf`.
- `GET /api/v1/auth/me` with a fresh account check (`UserProfileService`).
- 18 new unit tests (488 total); the full-stack PostgreSQL test covers register → login → me.

### Changed
- Existing endpoints other than health, register and login now require a bearer token.

### Added — Phase 7C: login
- `POST /api/v1/auth/login` (username or e-mail): HS256 access token (15 min) and profile; one `401 INVALID_CREDENTIALS` for every failure with equalized timing.
- Temporary lock-out (`V3__login_lockout.sql`, `security.login.*`) with atomic `UPDATE ... RETURNING` counters; hash upgrade on login.
- `JwtService`, `AuthenticatedUser`; JWT settings (`security.jwt-*`, `PPMS_JWT_SECRET`, masked in logs); JJWT 0.12.6.
- Login auditing (`LOGIN_SUCCEEDED`, `LOGIN_FAILED` with reasons, no secrets).
- 26 new unit tests (470 total) and 3 more opt-in PostgreSQL tests (24 total).

### Changed
- Roadmap: Phase 7 now 7A–7E (50 sub-phases); planned migrations after V3 renumbered.
- `JWT_SECRET` is now required at startup (`PPMS_JWT_SECRET`).

### Added — Phase 7B: registration
- `POST /api/v1/auth/register`: CUSTOMER accounts with full validation (password policy included, never echoed), 201 with `Location` and the public profile, 409 for taken username/e-mail including concurrent races.
- Audit logging (`AuditEvent`, `AuditLogger`, `JdbcAuditLogger`) with a guard against credential-like data; `RequestMetadata` (request id, IP) passed from controllers to services.
- `TransactionOperations` interface; `Validator.objectRule`; `Controller.metadataOf`.
- 22 new unit tests (444 total) and an opt-in full-stack PostgreSQL registration test (21 opt-in total).

### Added — Phase 7A: identity schema & passwords
- `V2__identity_and_access.sql`: users (normalized, partial unique indexes, soft delete), roles (seeded), permissions, junction tables, refresh and password-reset tokens (hashes only), audit log.
- `RoleCode`, `UserStatus` with a migration-sync test; `User` entity; `UserRepository` + `JdbcUserRepository` (roles via `array_agg`, no N+1).
- `PasswordHasher` (BCrypt over a SHA-256 pre-hash, configurable cost, production minimum 10) and `PasswordPolicy` (NIST-style).
- `security.bcrypt-cost` setting; jBCrypt 0.4.
- 34 new unit tests (422 total) and 6 more opt-in PostgreSQL integration tests (20 total).

### Changed
- Roadmap: Phase 7 re-split into 7A–7D (49 sub-phases).

### Added — Phase 6C: transactions & paged queries
- `TransactionManager`: thread-bound transactional connections, commit/rollback, restored connection state, nested calls joining with rollback-only semantics, selectable isolation; used as the `JdbcTemplate` connection provider.
- `PageSql` and `JdbcTemplate.queryPage`: whitelisted `ORDER BY` with explicit nulls ordering and an id tie-break, bound `LIMIT`/`OFFSET`, COUNT skipped on the last page; `SortFields.tieBreakColumn`.
- `JdbcExecutorBenchmark` and the JDBC section of `docs/EXECUTOR_COMPARISON.md`.
- 21 new unit tests (388 total) and 5 more opt-in PostgreSQL integration tests (14 total).

### Added — Phase 6B: JDBC foundation
- `JdbcTemplate`: query, queryForOptional, queryForObject, queryForLong, update, insertAndReturnId (generated keys), batchUpdate — with centralized resource handling.
- `RowMapper<T>`, `Columns` (null-safe numeric reads, java.time, enums), `SqlParameters` (Java 21 pattern-switch binding; rejects `double`/`float`).
- `ConnectionProvider` abstraction (`DataSourceConnectionProvider`).
- SQLSTATE-based translation: `DataAccessException`, `DataIntegrityViolationException` (unique, foreign key, check, not null, exclusion), `TransientDataAccessException`; HTTP mapping to 409 `DUPLICATE_RESOURCE` / `RESOURCE_IN_USE` / `CONSTRAINT_VIOLATION`, 503 with `Retry-After`, 500.
- `ApplicationContext.jdbcTemplate()` shared by future repositories.
- 29 new unit tests (367 total) and 4 more opt-in PostgreSQL integration tests (9 total).

### Changed
- Roadmap: Phase 6B split into 6B (JDBC foundation) and 6C (transactions & paged queries).

### Added — Phase 6A: PostgreSQL setup
- Docker Compose with PostgreSQL 16 (localhost-only, health check, `ppms_test` database for integration tests).
- PostgreSQL driver, HikariCP 6.2.1 and Flyway 10.21.0.
- `DatabaseConfig` (`db.*` / `PPMS_DB_*`); password required from the environment and masked in `toString`.
- HikariCP pool opened at startup and closed last on shutdown; Flyway migrations on startup; `V1__baseline.sql` (btree_gist).
- Fail-fast startup with actionable `DatabaseStartupException` messages; exit code 1.
- `DatabaseHealthIndicator`: `/api/v1/health` reports the database and answers 503 when it is down.
- 25 new unit tests (338 total) and 5 opt-in PostgreSQL integration tests.

### Changed
- `ApplicationContext` takes a `DatabaseFactory` (PostgreSQL by default).
- The planned `updated_at` trigger was dropped: timestamps come from the application `Clock`.

### Added — Phase 5B: domain & persistence abstractions
- `BaseEntity`: id assigned once, audit timestamps, final id-based `equals` with a class-constant `hashCode`.
- `paging` package: `Sort`, `PageRequest` (overflow-safe offset), `Page`, `SortFields` (whitelisted API fields → validated SQL columns).
- `ServerRequest.pageRequest(sortFields)`: `page`/`size`/`sort` parsing with 400 on invalid values; `PageResponse.from(Page)`.
- `CrudRepository<T, ID>` contract; thread-safe `InMemoryRepository` test fixture.
- Mapper convention and module anatomy, demonstrated by a test-only miniature module.
- 40 new tests (313 total).

### Added — Phase 5A: application wiring
- `ApplicationContext` composition root (constructor injection, dependency order, LIFO resource closing with aggregated failures).
- `Controller` abstraction: modules register their own routes.
- Health service layer: `HealthIndicator` strategy, `DefaultHealthService`, `DiskSpaceHealthIndicator`; `GET /api/v1/health` reports `components` and returns `503 SERVICE_UNAVAILABLE` when any is DOWN.
- Mockito 5.14.2 for unit tests.
- 14 new tests (273 total).

### Changed
- `PetrolPumpApplication` only manages the lifecycle (`NEW -> RUNNING -> STOPPED`, not restartable).
- `HealthHandler` replaced by `HealthController` + `HealthService`.

### Added — Phase 4B: validation
- `Rule<T>` functional interface with short-circuiting composition.
- `Rules`: notNull, notBlank, length (code points), maxLength, matches, oneOf, min/max/between (any `Comparable`), positive, positiveOrZero, maxDecimalPlaces, notInFuture/notInPast (clock-based), notEmpty, maxSize.
- `DomainRules`: codes, price per litre, litres, amounts, Indian mobile numbers, e-mail, GSTIN with Luhn mod 36 check character.
- `Validator<T>` builder: all field errors in one pass, one message per field, cross-field checks, sensitive fields, nested objects and collections with paths like `items[1].quantityLitres`.
- `ServerRequest.bodyAs(type, validator)`: 400 for malformed input, 422 with every field error for invalid values.
- 41 new tests (259 total).

### Added — Phase 4A: JSON & DTOs
- Jackson 2.18.2 (databind + JSR-310) via the Jackson BOM.
- `JsonCodec`: single shared, strict `ObjectMapper` (ISO-8601 dates with offsets kept, unknown fields / null primitives / fractional ints / trailing content rejected, exact `BigDecimal`); client-safe error messages with JSON paths.
- `ApiResponse<T>`, `ErrorResponse`, `PageResponse<T>` envelope records with pinned field order.
- `ServerRequest.bodyAs(type)`: JSON body binding with `415 UNSUPPORTED_MEDIA_TYPE` and `400` rules.
- `ResponseWriter`: envelopes serialized by Jackson; timestamps from an injectable `Clock`.
- 27 new tests (218 total).

### Changed
- `ServerResponse.SuccessBody` carries a data object instead of pre-serialized JSON; health returns a `HealthResponse` DTO.

### Removed
- `JsonWriter` (hand-written JSON stopgap) and the static `HttpResponses` writer.

### Added — Phase 3B: middleware & error handling
- Middleware chain and `HttpPipeline`: global middleware → exception boundary → routing → route middleware → handler.
- `RequestContextMiddleware`: validated or generated `X-Request-Id`, SLF4J MDC (`%X{requestId}` in every log line), access log.
- `SecurityHeadersMiddleware`: `nosniff`, `X-Frame-Options`, CSP, `Referrer-Policy`, `Cache-Control: no-store`.
- `CorsMiddleware` + `CorsConfig` (`cors.*` properties): exact origin allow-list, preflight handling, `403 CORS_REJECTED`.
- Full `ApiException` hierarchy (404, 405, 409, 401, 403, 422, 501) and central `ExceptionMapper`; error bodies include `requestId` and `fieldErrors`.
- 55 new tests (191 total).

### Changed
- `ServerRequest` is created before routing: lazy method/query parsing, route bound after matching, typed attributes.
- `HttpServerApplication` takes an `HttpPipeline`; `PetrolPumpApplication` takes a `CorsConfig`.

### Added — Phase 3A: routing
- `Router` with method + path-template matching, path variables, specificity ordering (literal beats variable), HEAD fallback to GET, 405 with `Allow`, 501 for unknown methods, and startup rejection of conflicting routes.
- `QueryParameters` (UTF-8 decoding, repeated keys, 100-parameter cap) and `RequestPath` (split-then-decode, one trailing slash ignored).
- `ServerRequest` / `ServerResponse` / `RequestHandler`: handlers no longer touch `HttpExchange`; response bodies are a sealed type.
- `ApiException` base with `BadRequestException` (400) and `PayloadTooLargeException` (413); 1 MiB request body limit.
- 72 new tests (136 total).

### Changed
- `HttpServerApplication` and `PetrolPumpApplication` take a `Router` instead of a path map.

### Fixed
- Oversized uploads are partially drained before responding so clients reliably receive the 413.

### Added — Phase 2: Core Java HTTP server
- Embedded `jdk.httpserver` server with configurable host, port (0 = OS-assigned), backlog and grace period.
- Request executors: bounded `ThreadPoolExecutor` (named threads, bounded queue, caller-runs back-pressure) or virtual threads, via `server.executor`.
- `RootHandler`: 404/500 JSON envelopes, guaranteed exchange close, access logging.
- `GET /api/v1/health` liveness endpoint.
- Graceful shutdown: stop accepting, drain in-flight requests, then stop the executor.
- Executor comparison benchmark and `docs/EXECUTOR_COMPARISON.md`.
- 33 new tests (64 total) including HTTP integration and concurrency tests.

### Changed
- `ServerConfig` gains `executorType` and `queueCapacity`; enum parsing moved to generic `EnumParser`.

### Added — Phase 1B: architecture & design docs
- `docs/ARCHITECTURE.md`: system architecture, HttpServer rationale, request lifecycle, threading model, frontend–backend contract and auth flow, target directory structure.
- `docs/DATABASE_DESIGN.md`: ER diagrams, catalogue of 37 tables, data type conventions, normalization decisions, indexing strategy, inventory concurrency strategy, Flyway migration plan.
- `docs/API_DOCUMENTATION.md`: REST conventions, response/error envelopes, status and error codes, pagination contract, endpoint catalogue with role access.
- Phase 1B and Phase 2 acceptance criteria in `DEVELOPMENT_PLAN.md`.

### Added — Phase 1A: backend scaffold & configuration
- Monorepo layout with `backend/` (Maven, Java 21) and reserved `frontend/`.
- Layered package structure under `com.petrolpump` with documented responsibilities.
- SLF4J + Logback logging with console and rolling file output.
- Layered configuration: `application.properties` → `PPMS_*` environment variables → `-D` system properties.
- Validated, immutable configuration records: `ApplicationInfo`, `ServerConfig`; `Environment` enum.
- `PetrolPumpApplication` bootstrap with fail-fast configuration errors and a JVM shutdown hook.
- 31 unit tests (JUnit 5).
- README, development plan with sub-phase roadmap, Core Java concepts reference.
