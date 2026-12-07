# Progress

Legend: ✅ done · 🔄 in progress · ⏳ not started

| Phase | Status | Notes |
|-------|--------|-------|
| 1A Backend scaffold & configuration | ✅ | 31 unit tests passing |
| 1B Architecture & design docs | ✅ | Architecture, database, API docs |
| 2 Core Java HTTP server | ✅ | 64 tests passing; health endpoint live |
| 3A Routing | ✅ | 136 tests passing |
| 3B Middleware & error handling | ✅ | 191 tests passing |
| 4A JSON & DTOs | ✅ | 218 tests in sandbox; Jackson behaviour to be confirmed by `mvn test` |
| 4B Validation | ✅ | 259 tests passing |
| 5A Application wiring | ✅ | 273 tests in sandbox; Mockito-based tests to be confirmed by `mvn test` |
| 5B Domain & persistence abstractions | ✅ | 313 tests passing |
| 6A PostgreSQL setup | ✅ | 338 unit tests in sandbox + 5 PostgreSQL integration tests (opt-in) |
| 6B JDBC foundation | ✅ | 367 unit tests + 9 PostgreSQL integration tests (opt-in) |
| 6C Transactions & paged queries | ✅ | 388 unit tests + 14 PostgreSQL integration tests (opt-in) |
| 7A Identity schema & passwords | ✅ | 422 unit tests + 20 PostgreSQL integration tests (opt-in) |
| 7B Registration | ✅ | 444 unit tests + 21 PostgreSQL integration tests (opt-in) |
| 7C Login | ✅ | 470 unit tests + 24 PostgreSQL integration tests (opt-in) |
| 7D Authentication | ✅ | 488 unit tests + 24 PostgreSQL integration tests (opt-in) |
| 7E Sessions | ✅ | 514 unit tests + 26 PostgreSQL integration tests (opt-in) |
| 7F Passwords & cleanup | ✅ | 540 unit tests + 30 PostgreSQL integration tests (opt-in) |
| 8A Permissions & authorization | ✅ | 557 unit tests + 31 PostgreSQL integration tests (opt-in) |
| 8B User administration | ✅ | 585 unit tests + 33 PostgreSQL integration tests (opt-in) |
| 9 Fuel categories | ✅ | 609 unit tests + 35 PostgreSQL integration tests (opt-in) |
| 10A Fuel tanks | ✅ | 639 unit tests + 38 PostgreSQL integration tests (opt-in) |
| 10B Tank calibration | ✅ | 658 unit tests + 40 PostgreSQL integration tests (opt-in) |
| 10C Stock movements | ✅ | 696 unit tests + 46 PostgreSQL integration tests (opt-in) |
| 11A Dispensers | ✅ | 732 unit tests + 51 PostgreSQL integration tests (opt-in) |
| 11B Nozzles | ✅ | 767 unit tests + 58 PostgreSQL integration tests (opt-in) |
| 11C Meter readings | ✅ | 805 unit tests + 63 PostgreSQL integration tests (opt-in) |
| 11D Nozzle maintenance | ✅ | 828 unit tests + 67 PostgreSQL integration tests (opt-in) |
| 12A Suppliers & purchase orders | ✅ | 852 unit tests + 71 PostgreSQL integration tests (opt-in) |
| 12B Fuel purchases | ✅ | 867 unit tests + 74 PostgreSQL integration tests (opt-in) |
| 13A–13C Sales, payments & concurrency | ✅ | 885 unit tests + 78 PostgreSQL integration tests (opt-in) |
| 14 – 28 | ⏳ | See [DEVELOPMENT_PLAN.md](DEVELOPMENT_PLAN.md) |

## Phase 1A — Backend scaffold & configuration ✅

| Commit | Functionality |
|--------|---------------|
| `chore: initialize monorepo with git and editor settings` | `.gitignore`, `.gitattributes`, `.editorconfig`, frontend placeholder |
| `build(backend): add Maven project descriptor for Java 21` | `pom.xml` |
| `feat(core): scaffold layered package structure` | 15 documented packages, `AppConstants` |
| `feat(logging): configure SLF4J with Logback` | `logback.xml`, `logback-test.xml` |
| `feat(config): add layered application properties loader` | `ApplicationProperties`, `ConfigurationException`, `.env.example` + 13 tests |
| `feat(config): add typed ApplicationInfo and ServerConfig records` | `Environment`, `ApplicationInfo`, `ServerConfig` + 13 tests |
| `feat(core): add application bootstrap with lifecycle and shutdown hook` | `PetrolPumpApplication` + 5 tests |
| `docs: add README with setup, configuration and author guide` | `README.md` |
| `docs(plan): add development roadmap with sub-phase split` | `DEVELOPMENT_PLAN.md` |
| `docs(java): add Core Java concepts reference for Phase 1A` | `docs/CORE_JAVA_CONCEPTS.md` |
| `docs: update progress and changelog for Phase 1A` | this file, `CHANGELOG.md` |

Acceptance criteria: all met (see DEVELOPMENT_PLAN.md).

## Phase 1B — Architecture & design docs ✅

| Commit | Functionality |
|--------|---------------|
| `docs(architecture): describe system architecture and layering` | Deployment views, layer stack and rules, package organization, wiring |
| `docs(architecture): explain HttpServer choice versus Spring Boot` | Rationale, Spring-to-Core-Java mapping, trade-offs |
| `docs(architecture): document request lifecycle and threading model` | 13-step lifecycle, sequence diagram, exception mapping, threading |
| `docs(architecture): document frontend-backend communication and auth flow` | JSON contract, interceptors, token flow, CORS |
| `docs(architecture): add target project directory structure` | Full monorepo tree |
| `docs(database): add ER diagrams and table catalogue` | 5 ER diagrams, 37 tables |
| `docs(database): add data type conventions, normalization and indexing strategy` | Types, JDBC mapping, 3NF, indexes |
| `docs(database): document inventory concurrency strategy and migration plan` | `SELECT FOR UPDATE` sale flow, Flyway plan |
| `docs(api): define REST API conventions and response envelope` | Envelopes, status and error codes, pagination |
| `docs(api): add endpoint catalogue and role access matrix` | All planned endpoints with access |
| `docs: update README, plan, progress and changelog for Phase 1B` | This file and related docs |

Acceptance criteria: all met (see DEVELOPMENT_PLAN.md).

## Phase 2 — Core Java HTTP server ✅

| Commit | Functionality |
|--------|---------------|
| `feat(config): add executor type and queue capacity to server settings` | `ExecutorType`, `EnumParser`, extended `ServerConfig` + tests |
| `feat(server): add named thread factory and request executors` | `NamedThreadFactory`, `ServerExecutors` (bounded pool / virtual), graceful executor shutdown + 8 tests |
| `feat(server): add JSON response writer with API envelopes` | `JsonWriter`, `HttpResponses` + 4 tests |
| `feat(server): add root handler with 404, 500 and access logging` | `RootHandler`, `FakeHttpExchange` test double + 6 tests |
| `feat(health): add GET /api/v1/health liveness endpoint` | `HealthHandler` + 2 tests |
| `feat(server): add HttpServer bootstrap with graceful stop` | `HttpServerApplication` + 6 integration tests |
| `test(server): add concurrency and graceful shutdown tests` | 40 concurrent requests, in-flight drain on stop |
| `feat(core): wire HTTP server into application lifecycle` | `PetrolPumpApplication` serves HTTP, shutdown hook drains |
| `perf(server): add executor comparison benchmark and findings` | Benchmark + `docs/EXECUTOR_COMPARISON.md` |
| `docs(java): add Phase 2 Core Java concepts` | `docs/CORE_JAVA_CONCEPTS.md` |
| `docs: update README, API docs, plan, progress and changelog for Phase 2` | This file and related docs |

Acceptance criteria: all met (see DEVELOPMENT_PLAN.md).

## Phase 3A — Routing ✅

| Commit | Functionality |
|--------|---------------|
| `feat(server): add HttpMethod enum` | Case-sensitive method lookup + 2 tests |
| `feat(exception): add ApiException base with status and error code` | `ApiException`, `BadRequestException`, `PayloadTooLargeException` + 4 tests |
| `feat(server): add query parameter parsing with UTF-8 decoding` | `QueryParameters` + 9 tests |
| `feat(server): add path templates with variable extraction and specificity` | `PathTemplate` (sealed segments), `RequestPath` + 16 tests |
| `feat(server): add HttpRequest and HttpResponse abstractions` | Request/response types, `RequestHandler` + 12 tests |
| `feat(server): add Router with route registration and resolution` | `Router`, `Route`, sealed `RouteMatch` + 13 tests |
| `refactor(server): rename HttpRequest/HttpResponse to ServerRequest/ServerResponse` | Avoid shadowing by `java.net.http` imports |
| `refactor(server): dispatch requests through the Router` | `RootHandler`, writer, health endpoint migrated; 501/404/405 |
| `fix(server): drain oversized request bodies so the 413 reaches the client` | Lingering-close fix found by integration test |
| `test(server): add routing integration tests over real HTTP` | 10 end-to-end routing tests |
| `docs(java): add Phase 3A Core Java concepts` | `docs/CORE_JAVA_CONCEPTS.md` |
| `docs: update API docs, architecture, plan, progress and changelog for Phase 3A` | This file and related docs |

Acceptance criteria: all met (see DEVELOPMENT_PLAN.md).

## Phase 3B — Middleware & error handling ✅

| Commit | Functionality |
|--------|---------------|
| `feat(server): make ServerRequest available before routing with typed attributes` | Lazy parsing, `bindRoute`, `AttributeKey<T>`, `NotImplementedException` + 10 tests |
| `feat(exception): add API exception hierarchy` | 404/405/409/401/403/422 exceptions, `FieldError` + 5 tests |
| `feat(server): add central exception mapper` | `ExceptionMapper`, error body with requestId and fieldErrors + 9 tests |
| `feat(server): add middleware chain` | `Middleware`, `MiddlewareChain` + 5 tests |
| `refactor(server): introduce HttpPipeline with exception boundary and route dispatch` | `HttpPipeline`, slim `RootHandler` + 5 tests |
| `feat(middleware): add request context middleware with X-Request-Id and MDC` | Request id, MDC, access log + 6 tests |
| `feat(middleware): add security headers middleware` | 5 security headers + 2 tests |
| `feat(config): add CORS configuration` | `CorsConfig`, `getList`/`getLong` + 8 tests |
| `feat(middleware): add CORS middleware with preflight handling` | Preflight + actual-request CORS + 6 tests |
| `feat(core): wire the middleware pipeline into the application` | Pipeline order in `PetrolPumpApplication` + 1 test |
| `test(middleware): add middleware integration tests over real HTTP` | 5 end-to-end tests |
| `docs(java): add Phase 3B Core Java concepts` | `docs/CORE_JAVA_CONCEPTS.md` |
| `docs: update API docs, architecture, README, plan, progress and changelog for Phase 3B` | This file and related docs |

Acceptance criteria: all met (see DEVELOPMENT_PLAN.md).

## Phase 4A — JSON & DTOs ✅

| Commit | Functionality |
|--------|---------------|
| `build(backend): add Jackson databind and JSR-310 via the Jackson BOM` | `pom.xml` |
| `feat(util): add JsonCodec with a strict, preconfigured ObjectMapper` | `JsonCodec`, `JsonCodecException` + 10 contract tests |
| `feat(dto): add ApiResponse, ErrorResponse and PageResponse envelopes` | Envelope records + 9 tests |
| `feat(server): parse JSON request bodies with content-type checks` | `ServerRequest.bodyAs`, `UnsupportedMediaTypeException` + 4 tests |
| `refactor(server): serialize responses with Jackson through ResponseWriter` | `ResponseWriter`, `HealthResponse`; `JsonWriter` removed + 5 tests |
| `test(server): add JSON integration tests over real HTTP` | 4 end-to-end tests |
| `docs(java): add Phase 4A Core Java concepts` | `docs/CORE_JAVA_CONCEPTS.md` |
| `docs: update API docs, architecture, plan, progress and changelog for Phase 4A` | This file and related docs |

Verification note: the development sandbox has no access to Maven Central, so Jackson-backed
tests ran against an API-compatible stand-in there. `mvn clean test` with the real Jackson
2.18.2 is the authoritative run for this phase.

## Phase 4B — Validation ✅

| Commit | Functionality |
|--------|---------------|
| `feat(validation): add composable Rule abstraction` | `Rule<T>`: `of`, `and`, `withMessage` + 5 tests |
| `feat(validation): add general-purpose validation rules` | `Rules`: presence, strings, bounds, decimals, dates, collections + 10 tests |
| `feat(validation): add domain rules for codes, fuel, money, phones and GSTIN` | `DomainRules` incl. GSTIN check character + 9 tests |
| `feat(validation): add Validator builder collecting all field errors` | `Validator`, `ValidationResult`, cross-field, sensitive fields + 8 tests |
| `feat(validation): validate nested objects and collections with paths` | `nested`, `each` + 5 tests |
| `feat(server): read and validate request bodies in one call` | `ServerRequest.bodyAs(type, validator)` + 1 test |
| `test(validation): add validation integration tests over real HTTP` | 3 end-to-end tests |
| `docs(java): add Phase 4B Core Java concepts` | `docs/CORE_JAVA_CONCEPTS.md` |
| `docs: update API docs, architecture, plan, progress and changelog for Phase 4B` | This file and related docs |

Acceptance criteria: all met (see DEVELOPMENT_PLAN.md). Validation is plain Java, so every
test in this phase ran for real in the development sandbox.

## Phase 5A — Application wiring ✅

Phase 5 was split into 5A (wiring) and 5B (domain and persistence abstractions).

| Commit | Functionality |
|--------|---------------|
| `build(backend): add Mockito for unit tests` | `pom.xml`, surefire `argLine` |
| `feat(controller): add Controller abstraction for modular route registration` | `Controller` + 2 tests |
| `feat(service): add health service composed of pluggable health indicators` | `HealthIndicator`, `DefaultHealthService`, disk-space indicator + 7 tests |
| `refactor(controller): replace HealthHandler with HealthController backed by HealthService` | 200/503 health endpoint + 3 tests |
| `feat(core): add ApplicationContext composition root` | `ApplicationContext`, lifecycle states + 11 tests |
| `docs(java): add Phase 5A Core Java concepts` | `docs/CORE_JAVA_CONCEPTS.md` |
| `docs: update plan, API docs, architecture, progress and changelog for Phase 5A` | This file and related docs |

Verification note: Mockito is not reachable from the development sandbox; tests using it ran
against an API-compatible stand-in there. `mvn clean test` is the authoritative run.

## Phase 5B — Domain & persistence abstractions ✅

| Commit | Functionality |
|--------|---------------|
| `feat(entity): add BaseEntity with id-based equality and audit timestamps` | `BaseEntity` + 7 tests |
| `feat(paging): add Sort, PageRequest and Page value types` | Paging records + 8 tests |
| `feat(paging): add SortFields whitelist mapping API properties to columns` | `SortFields` + 7 tests |
| `feat(dto): convert repository pages to PageResponse` | `PageResponse.from(Page)` + 1 test |
| `feat(server): parse page, size and sort query parameters` | `ServerRequest.pageRequest(sortFields)` + 6 tests |
| `feat(repository): add generic CrudRepository contract` | `CrudRepository<T, ID>` |
| `test(repository): add thread-safe in-memory repository fixture` | `InMemoryRepository` + 8 tests incl. concurrency |
| `test(mapper): demonstrate the entity-to-DTO mapping convention end to end` | Miniature module + 3 tests |
| `docs(java): add Phase 5B Core Java concepts` | `docs/CORE_JAVA_CONCEPTS.md` |
| `docs: update architecture, API docs, plan, progress and changelog for Phase 5B` | This file and related docs |

Acceptance criteria: all met (see DEVELOPMENT_PLAN.md). Phase 5B is plain Java; every test ran
for real in the development sandbox.

## Phase 6A — PostgreSQL setup ✅

| Commit | Functionality |
|--------|---------------|
| `build(backend): add PostgreSQL driver, HikariCP and Flyway` | `pom.xml` |
| `chore(docker): add Docker Compose with PostgreSQL 16 for development` | `docker-compose.yml`, test database init script |
| `feat(config): add DatabaseConfig with masked password` | `DatabaseConfig`, `db.*` properties + 6 tests |
| `feat(database): add Database handle and HikariCP pool factory` | `Database`, `HikariPools` + 3 tests |
| `feat(database): add Flyway migrator and baseline migration` | `FlywayMigrator`, `V1__baseline.sql` + 4 tests |
| `feat(database): open and migrate the database with fail-fast startup` | `DatabaseFactory`, `PostgresDatabaseFactory`, `DatabaseStartupException` + 6 tests |
| `feat(health): add database health indicator` | `DatabaseHealthIndicator` + 4 tests |
| `feat(core): open the database in the application context` | Context wiring, `TestDatabases` fixture + 2 tests |
| `test(database): add opt-in PostgreSQL integration tests` | 5 tests, run with `PPMS_TEST_DB_URL` |
| `docs(java): add Phase 6A Core Java concepts` | `docs/CORE_JAVA_CONCEPTS.md` |
| `docs: update README, architecture, database, API docs, plan, progress and changelog for Phase 6A` | This file and related docs |

Verification note: the development sandbox has no PostgreSQL and no access to Maven Central.
HikariCP/Flyway usage was compile-checked against API-compatible stand-ins; startup sequencing,
health checks and configuration are unit-tested with mocked JDBC. The PostgreSQL integration
tests run on a machine with `docker compose up -d` and `PPMS_TEST_DB_URL` set.

## Phase 6B — JDBC foundation ✅

The original Phase 6B was split into 6B (JDBC foundation) and 6C (transactions & paged queries).

| Commit | Functionality |
|--------|---------------|
| `feat(jdbc): add RowMapper and null-safe column readers` | `RowMapper`, `Columns` + 5 tests |
| `feat(jdbc): add type-safe SQL parameter binding` | `SqlParameters` + 4 tests |
| `feat(jdbc): translate SQL exceptions by SQLSTATE` | `DataAccessException` hierarchy, `SqlExceptionTranslator` + 4 tests |
| `feat(server): map database exceptions to HTTP responses` | 409 / 503 / 500 mapping + 3 tests |
| `feat(jdbc): add ConnectionProvider abstraction` | `ConnectionProvider`, `DataSourceConnectionProvider` + 1 test |
| `feat(jdbc): add JdbcTemplate for queries, updates, generated ids and batches` | `JdbcTemplate` + 12 tests |
| `feat(core): provide a shared JdbcTemplate from the application context` | Context wiring |
| `test(jdbc): add opt-in JdbcTemplate integration tests against PostgreSQL` | 4 tests with `PPMS_TEST_DB_URL` |
| `docs(java): add Phase 6B Core Java concepts` | `docs/CORE_JAVA_CONCEPTS.md` |
| `docs: update plan, API docs, architecture, progress and changelog for Phase 6B` | This file and related docs |

Verification note: all JDBC logic is unit-tested with mocked `java.sql` interfaces in the sandbox
(a manual mutation check confirmed the release guarantees are protected). The PostgreSQL
integration tests need `docker compose up -d` and `PPMS_TEST_DB_URL`.

## Phase 6C — Transactions & paged queries ✅

| Commit | Functionality |
|--------|---------------|
| `feat(jdbc): add TransactionManager with thread-bound connections` | `TransactionManager` + 11 tests (2 mutation-checked) |
| `feat(core): make the shared JdbcTemplate transaction-aware` | Context wiring |
| `feat(jdbc): build ORDER BY / LIMIT / OFFSET from whitelisted sort fields` | `PageSql`, `SortFields.tieBreakColumn` + 6 tests |
| `feat(jdbc): add paged queries with count skipping` | `JdbcTemplate.queryPage` + 4 tests |
| `test(jdbc): add opt-in transaction and paging integration tests` | 5 tests incl. `SELECT ... FOR UPDATE` under concurrency |
| `perf(jdbc): add the executor comparison with real JDBC` | `JdbcExecutorBenchmark`, prediction in `EXECUTOR_COMPARISON.md` |
| `docs(java): add Phase 6C Core Java concepts` | `docs/CORE_JAVA_CONCEPTS.md` |
| `docs: update plan, architecture, database design, progress and changelog for Phase 6C` | This file and related docs |

Verification note: transaction and paging logic is unit-tested with mocked JDBC in the sandbox;
the integration tests and the JDBC benchmark need PostgreSQL (`docker compose up -d`).

## Phase 7A — Identity schema & passwords ✅

Phase 7 was re-split into 7A (identity schema & passwords), 7B (registration), 7C (login & JWT)
and 7D (token lifecycle).

| Commit | Functionality |
|--------|---------------|
| `build(backend): add jBCrypt for password hashing` | `pom.xml` |
| `feat(db): add identity and access schema (V2)` | `V2__identity_and_access.sql` |
| `feat(enums): add RoleCode and UserStatus kept in sync with the schema` | Enums + 3 sync tests |
| `feat(entity): add User entity with normalized identity and roles` | `User`, `UserRestorer` + 8 tests |
| `feat(repository): add UserRepository with JDBC implementation` | `UserRepository`, `JdbcUserRepository`, in-memory fake + 4 tests |
| `feat(security): add BCrypt password hashing with SHA-256 pre-hash` | `PasswordHasher`, `SecurityConfig` + 11 tests |
| `feat(security): add NIST-style password policy` | `PasswordPolicy`, common-password list + 8 tests |
| `feat(core): wire security config, password hashing and users into the context` | Context wiring |
| `test(repository): add opt-in user repository integration tests` | 6 tests with `PPMS_TEST_DB_URL` |
| `docs(java): add Phase 7A Core Java concepts` | `docs/CORE_JAVA_CONCEPTS.md` |
| `docs: update plan, architecture, database design, progress and changelog for Phase 7A` | This file and related docs |

Verification note: every commit of this phase was checked out and re-tested individually
(all green). jBCrypt was replaced in the sandbox by an API-compatible stand-in that reproduces
BCrypt's 72-byte truncation, so the pre-hash tests are meaningful there; real BCrypt and the
PostgreSQL tests run with `mvn test` on a machine with the dependencies and `PPMS_TEST_DB_URL`.

## Phase 7B — Registration ✅

| Commit | Functionality |
|--------|---------------|
| `feat(validation): add whole-object rules reported under a field` | `Validator.objectRule` + 1 test |
| `feat(auth): add registration request, user response and validator` | DTOs, `UserMapper`, `RegisterRequestValidator` + 6 tests |
| `refactor(jdbc): extract TransactionOperations interface for services` | `TransactionOperations` + 1 test |
| `feat(audit): add audit logging to audit_logs` | `AuditEvent`, `AuditLogger`, `JdbcAuditLogger`, `RequestMetadata` + 3 tests |
| `feat(auth): add registration service` | `DefaultRegistrationService` + 5 tests (race mutation-checked) |
| `feat(auth): add POST /api/v1/auth/register endpoint` | `AuthController`, `Controller.metadataOf` + 2 tests |
| `feat(core): wire registration into the application` | Context wiring |
| `test(auth): add registration end-to-end tests` | 4 HTTP tests + 1 opt-in full-stack PostgreSQL test |
| `docs(java): add Phase 7B Core Java concepts` | `docs/CORE_JAVA_CONCEPTS.md` |
| `docs: update API docs, architecture, plan, progress and changelog for Phase 7B` | This file and related docs |

Acceptance criteria: all met. The full-stack registration test against PostgreSQL runs with
`PPMS_TEST_DB_URL`.

## Phase 7C — Login ✅

Phase 7 was split again before starting: 7C (login), 7D (authentication), 7E (token lifecycle).

| Commit | Functionality |
|--------|---------------|
| `build(backend): add JJWT for signed access tokens` | `pom.xml` |
| `feat(db): add temporary login lock-out (V3)` | `V3__login_lockout.sql`, entity/repository support + 1 test |
| `feat(repository): count failed logins atomically` | `UPDATE ... RETURNING` counters + 3 tests |
| `feat(config): add JWT and login lock-out settings` | `SecurityConfig` + 5 tests |
| `feat(security): add JWT access tokens` | `JwtService`, `AuthenticatedUser` + 9 tests |
| `feat(auth): add login service with lock-out and hash upgrades` | `DefaultLoginService`, DTOs, validator + 8 tests |
| `feat(auth): add POST /api/v1/auth/login endpoint` | Controller route, context wiring |
| `test(auth): add login end-to-end tests` | 3 HTTP tests |
| `test(auth): add opt-in PostgreSQL login tests` | 3 opt-in tests (counters, concurrency, register → login) |
| `docs(java): add Phase 7C Core Java concepts` | `docs/CORE_JAVA_CONCEPTS.md` |
| `docs: update plan, API docs, database design, README, progress and changelog for Phase 7C` | This file and related docs |

Verification note: JJWT was replaced in the sandbox by a stand-in with real HMAC-SHA256 signing
and JJWT's exception types, so signature, expiry and claim checks ran for real; `mvn test` with
the real JJWT and the PostgreSQL tests (`PPMS_TEST_DB_URL`) are the authoritative runs.

## Phase 7D — Authentication ✅

| Commit | Functionality |
|--------|---------------|
| `feat(server): add route access metadata, authenticated by default` | `RouteAccess`, `publicGet`/`publicPost` + 3 tests |
| `feat(middleware): add bearer-token authentication middleware` | `AuthenticationMiddleware`, `Controller.principalOf` + 6 tests (mutation-checked) |
| `feat(user): add current-user profile service` | `UserProfileService` + 2 tests |
| `feat(auth): require authentication by default and add GET /api/v1/auth/me` | Public routes marked, middleware installed, `/auth/me` + 2 tests |
| `test(auth): add authentication end-to-end tests` | 5 HTTP tests with the full middleware stack |
| `test(auth): extend the full-stack PostgreSQL test to /auth/me` | Opt-in register → login → me |
| `docs(java): add Phase 7D Core Java concepts` | `docs/CORE_JAVA_CONCEPTS.md` |
| `docs: update API docs, architecture, README, plan, progress and changelog for Phase 7D` | This file and related docs |

Acceptance criteria: all met.

## Phase 7E — Sessions ✅

Phase 7E was split before starting: 7E (sessions) and 7F (passwords & cleanup).

| Commit | Functionality |
|--------|---------------|
| `feat(security): add opaque token generation and hashing` | `OpaqueTokens` + 2 tests |
| `feat(config): add refresh-token settings` | `RefreshTokenConfig` + 3 tests |
| `feat(repository): add refresh-token storage with single-use revocation` | `RefreshToken`, repository (JDBC + fake) + 4 tests |
| `refactor(repository): make refresh-token rotation one atomic operation` | `rotate(...)` replaces two calls (design fix found while testing) |
| `feat(auth): add refresh-token sessions with rotation and reuse detection` | `RefreshTokenService` + 7 tests (16 concurrent refreshes) |
| `feat(server): add cookie reading and Set-Cookie support` | `ServerRequest.cookie`, `ResponseCookie` + 5 tests |
| `feat(auth): add refresh and logout endpoints with an HttpOnly session cookie` | `SessionService`, `SessionController`, `RefreshCookies`, wiring + 1 test |
| `test(auth): add session end-to-end tests` | 4 HTTP tests |
| `test(auth): add opt-in PostgreSQL session tests` | 2 opt-in tests + full-stack session flow |
| `docs(java): add Phase 7E Core Java concepts` | `docs/CORE_JAVA_CONCEPTS.md` |
| `docs: update plan, API docs, README, architecture, progress and changelog for Phase 7E` | This file and related docs |

Acceptance criteria: all met.

## Phase 7F — Passwords & cleanup ✅

| Commit | Functionality |
|--------|---------------|
| `feat(repository): add bulk revocation and cleanup for refresh tokens` | `revokeAllForUser`, `deleteExpired` + 2 tests |
| `feat(repository): add password-reset token storage` | `PasswordResetTokenRepository` (JDBC + fake) + 4 tests |
| `feat(config): add password-reset settings and notifiers` | `PasswordResetConfig`, `PasswordResetNotifier` + 3 tests |
| `feat(auth): add password change and reset service` | `PasswordService`, DTOs, `InvalidResetTokenException` + 8 tests (mutation-checked) |
| `feat(auth): add password change, forgot and reset endpoints` | `PasswordController`, validators, wiring |
| `feat(scheduling): add scheduled token cleanup` | `ScheduledTasks`, `TokenCleanupJob` + 4 tests (mutation-checked) |
| `feat(core): run the token cleanup in the background` | Context + application lifecycle + 1 test |
| `test(auth): add password flow end-to-end tests` | 4 HTTP tests |
| `test(auth): add opt-in PostgreSQL password and cleanup tests` | 4 opt-in tests |
| `docs(java): add Phase 7F Core Java concepts` | `docs/CORE_JAVA_CONCEPTS.md` |
| `docs: update API docs, README, architecture, plan, progress and changelog for Phase 7F` | This file and related docs |

Acceptance criteria: all met. **Phase 7 (authentication) is complete.**

## Phase 8A — Permissions & authorization ✅

Phase 8 was split before starting: 8A (permissions & authorization) and 8B (user administration).

| Commit | Functionality |
|--------|---------------|
| `feat(security): add permissions and the role-permission mapping` | `Permission`, `RolePermissions` + 5 tests |
| `feat(db): seed identity permissions and role mapping (V4)` | `V4__seed_permissions.sql` + 2 sync tests (mutation-checked) |
| `feat(server): let routes require a permission` | `Route.permission`, builder overloads + 4 tests |
| `feat(middleware): add permission-based authorization middleware` | `AuthorizationMiddleware` + 5 tests |
| `feat(auth): enforce permissions and return them from /auth/me` | Pipeline wiring, `CurrentUserResponse` + 1 test |
| `test(auth): cover authorization end to end and the seeded mapping` | HTTP assertion + 1 opt-in test |
| `docs(java): add Phase 8A Core Java concepts` | `docs/CORE_JAVA_CONCEPTS.md` |
| `docs: update plan, API docs, database design, architecture, progress and changelog for Phase 8A` | This file and related docs |

Acceptance criteria: all met.

## Phase 8B — User administration ✅

| Commit | Functionality |
|--------|---------------|
| `feat(repository): add user search, active-role counts and role locks` | `search`, `countActiveWithRole`, `lockRole`, LIKE escaping + 4 tests |
| `feat(user): add user administration service` | Roles/status rules, last-SUPER_ADMIN guard + 9 tests (mutation-checked) |
| `feat(user): add user administration endpoints` | `UserAdminController`, validators, `UserAdminService` interface + 5 tests |
| `feat(bootstrap): create the first SUPER_ADMIN at startup` | `AdminBootstrap`, `BootstrapAdminConfig`, proxy JDBC test fake + 7 tests |
| `test(user): add user administration end-to-end tests` | 3 HTTP tests |
| `test(user): add opt-in PostgreSQL user administration tests` | 2 opt-in tests incl. concurrent mutual demotion |
| `docs(java): add Phase 8B Core Java concepts` | `docs/CORE_JAVA_CONCEPTS.md` |
| `docs: update API docs, README, architecture, plan, progress and changelog for Phase 8B` | This file and related docs |

Acceptance criteria: all met. `POST /users`, `GET /roles` and `GET /permissions` from the original
catalogue were outside 8B's criteria and are now tracked under *Deferred items* in the plan.
**Phase 8 (authorization) is complete.**

## Phase 9 — Fuel categories ✅

| Commit | Functionality |
|--------|---------------|
| `feat(db): add fuel categories, price history and fuel permissions (V5)` | Schema, permissions, role mapping |
| `feat(entity): add FuelCategory and FuelPriceChange` | Entity, restorer, history record + 6 tests |
| `refactor(jdbc): share LIKE escaping in SqlLike` | Shared helper (no behaviour change) |
| `feat(repository): add fuel category and price history repositories` | JDBC + fakes + 4 tests |
| `feat(fuel): add fuel category service` | Service, DTOs, mapper, validators + 7 tests (mutation-checked) |
| `feat(fuel): add fuel category endpoints` | Controller, wiring + 4 tests |
| `test(fuel): add fuel category end-to-end tests` | 3 HTTP tests (permission matrix per role) |
| `test(fuel): add opt-in PostgreSQL fuel category tests` | 2 opt-in tests incl. concurrent re-pricing |
| `docs(java): add Phase 9 Core Java concepts` | `docs/CORE_JAVA_CONCEPTS.md` |
| `docs: update API docs, plan, database design, architecture, progress and changelog for Phase 9` | This file and related docs |

Acceptance criteria: all met.

## Phase 10A — Fuel tanks ✅

Phase 10 was split before starting: 10A (tanks), 10B (calibration), 10C (stock movements).

| Commit | Functionality |
|--------|---------------|
| `feat(db): add fuel tanks, the stock ledger and tank permissions (V6)` | Schema with CHECK invariants, ledger, permissions |
| `feat(entity): add FuelTank, stock movements and tank enums` | Entity, restorer, ledger record, enums + 8 tests |
| `feat(repository): add tank and stock ledger repositories` | JDBC + fakes; fuel categories now "in use" with tanks + 3 tests |
| `feat(tank): add fuel tank service` | Service, DTOs, mapper, validators + 10 tests (mutation-checked) |
| `refactor(controller): share query parameter parsing` | `QueryParams` (no behaviour change) + 2 tests |
| `feat(tank): add fuel tank endpoints` | Controller, wiring + 4 tests |
| `test(tank): add fuel tank end-to-end tests` | 3 HTTP tests (categories and tanks together) |
| `test(tank): add opt-in PostgreSQL fuel tank tests` | 3 opt-in tests (ledger, CHECK, foreign key) |
| `docs(java): add Phase 10A Core Java concepts` | `docs/CORE_JAVA_CONCEPTS.md` |
| `docs: update plan, API docs, database design, architecture, progress and changelog for Phase 10A` | This file and related docs |

Acceptance criteria: all met. Verification note: the sandbox was reset before this phase; the
project was restored from `ppms-phase-9.zip` and the verification harness rebuilt from the build
transcript, reproducing the Phase 9 result exactly (609 passed, 35 skipped) before any change.

## Phase 10B — Tank calibration ✅

| Commit | Functionality |
|--------|---------------|
| `feat(db): add tank calibration charts and the calibration permission (V7)` | Schema, `TANK_CALIBRATE` |
| `feat(entity): add the calibration chart value object` | `CalibrationPoint`, `CalibrationChart` (TreeMap, interpolation) + 6 tests |
| `feat(repository): add tank calibration repository` | JDBC (batch insert) + fake + 1 test |
| `feat(tank): add tank calibration service` | Service, DTOs, validators + 5 tests |
| `feat(tank): add tank calibration endpoints` | Controller, `QueryParams.requiredDecimalParam`, wiring + 4 tests |
| `test(tank): add tank calibration end-to-end tests` | 3 HTTP tests |
| `test(tank): add opt-in PostgreSQL calibration tests` | 2 opt-in tests incl. 8 concurrent replaces |
| `docs(java): add Phase 10B Core Java concepts` | `docs/CORE_JAVA_CONCEPTS.md` |
| `docs: update plan, API docs, database design, progress and changelog for Phase 10B` | This file and related docs |

Acceptance criteria: all met.

## Phase 10C — Stock movements ✅

| Commit | Functionality |
|--------|---------------|
| `feat(config): add the business time zone (app.time-zone)` | Application clock in `Asia/Kolkata` by default + 2 tests |
| `feat(db): widen the stock ledger for adjustments and seed STOCK_ADJUST` | `V8`, movement types with sign rules, `STOCK_ADJUST` (SA, A, M) + 2 tests |
| `feat(inventory): book stock gains and losses under the tank row lock` | `DefaultStockMovementService.adjust`, DTOs, mapper, validator + 8 tests |
| `feat(inventory): list a tank's stock movements by date range` | Ledger search (days in the business zone, type), single row, `QueryParams.dateParam`, controller, wiring + 9 tests |
| `feat(api): expose stock adjustments at POST /fuel-tanks/{id}/stock-adjustments` | Endpoint + 6 controller/HTTP tests |
| `feat(inventory): list low-stock tanks, most urgent first` | `LowStockRanking` (bounded `PriorityQueue`), `GET /fuel-tanks/low-stock` + 10 tests |
| `test(inventory): prove concurrent stock adjustments against PostgreSQL` | 6 opt-in tests: 200 concurrent adjustments, no overdraw, rollback, V8 checks, SQL filters |
| `fix(inventory): keep ledger times at microsecond precision` | Truncate to PostgreSQL precision + 1 test |
| `docs(java): add Phase 10C Core Java concepts` | `docs/CORE_JAVA_CONCEPTS.md` |
| `docs: update plan, API docs, database design, architecture, progress and changelog for Phase 10C` | This file and related docs |

Acceptance criteria: all met (refined before starting; see DEVELOPMENT_PLAN.md).

Verification note: the sandbox was reset again before this phase. The project was restored from
`ppms-phase-10B.zip` and the verification harness rebuilt; this time it compiles and runs against
the real Jackson (2.16.1) and SLF4J (1.7.36) jars available offline instead of stand-ins (the pom
pins Jackson 2.18.2 and SLF4J 2.0.16; Maven Central is not reachable here). The Phase 10B result
was reproduced exactly (658 passed, 40 skipped) before any change. The 46 PostgreSQL tests,
including the new concurrency tests, are opt-in and were not run here: run them with
`PPMS_TEST_DB_URL` set (see README) together with `mvn clean test`.

## Phase 11A — Dispensers ✅

Phase 11 was split before starting: 11A dispensers, 11B nozzles, 11C meter readings and
maintenance (see DEVELOPMENT_PLAN.md).

| Commit | Functionality |
|--------|---------------|
| `feat(db): add the dispensers table and dispenser permissions` | `V9`, `DispenserStatus`, three permissions, shared `MigrationSql` test helper + 2 tests |
| `feat(dispenser): add the Dispenser entity and its repositories` | Entity, restorer, JDBC repository, in-memory fake + 9 tests |
| `feat(dispenser): manage dispensers in DefaultDispenserService` | Service, DTOs, mapper, clock-aware validators + 16 tests |
| `feat(api): expose dispensers under /api/v1/dispensers` | Controller, wiring + 9 controller/HTTP tests |
| `test(dispenser): verify dispensers against PostgreSQL` | 5 opt-in tests: SQL round trip, indexes, V9 checks, search, concurrent creates |
| `docs(java): add Phase 11A Core Java concepts` | `docs/CORE_JAVA_CONCEPTS.md` |
| `docs: update plan, API docs, database design, architecture, progress and changelog for Phase 11A` | This file and related docs |

Acceptance criteria: all met (refined before starting; see DEVELOPMENT_PLAN.md). The workspace
from Phase 10C was still intact, so no restore was needed; the opt-in PostgreSQL tests (51) were
not run here — run them with `PPMS_TEST_DB_URL` set.

## Phase 11B — Nozzles ✅

| Commit | Functionality |
|--------|---------------|
| `test(db): list migrations in version order, as Flyway applies them` | Fix: `V10__` sorted before `V1__` by name + 1 test |
| `feat(db): add the fuel_nozzles table` | `V10`, `NozzleStatus`, `TankStatus` behaviour + 3 tests |
| `feat(nozzle): add the FuelNozzle entity and its repositories` | Entity, restorer, JDBC repository, in-memory fake + 6 tests |
| `feat(inventory): count tanks and dispensers with live nozzles as in use` | Real `isInUse` queries, tank fuel change blocked + 1 test |
| `feat(nozzle): manage nozzles in DefaultNozzleService` | Service with one lock order, DTOs, mapper, validators + 15 tests |
| `feat(api): expose nozzles under /dispensers/{id}/nozzles and /nozzles` | Controller, wiring + 9 controller/HTTP tests |
| `test(nozzle): verify nozzles and their locking against PostgreSQL` | 7 opt-in tests: constraints, in-use queries, fit-vs-delete races, no deadlocks |
| `docs(java): add Phase 11B Core Java concepts` | `docs/CORE_JAVA_CONCEPTS.md` |
| `docs: update plan, API docs, database design, architecture, progress and changelog for Phase 11B` | This file and related docs |

Acceptance criteria: all met (refined before starting; see DEVELOPMENT_PLAN.md). Found on the way:
the migration-file test sorted names as text, which broke as soon as `V10` existed; fixed in its own
commit before the migration. The 58 PostgreSQL tests are opt-in and were not run here.

## Phase 11C — Meter readings ✅

Split again before starting: maintenance records became Phase 11D (see DEVELOPMENT_PLAN.md).

| Commit | Functionality |
|--------|---------------|
| `feat(db): add shifts and nozzle meter readings` | `V11`, three permissions, employees see nozzles |
| `feat(reading): add shifts, meter readings and their repositories` | `Shift`, `MeterReading`, nozzle totalizer moves, JDBC repositories, fakes + 13 tests |
| `feat(reading): open, close and correct shift meter readings` | Service, DTOs, validators + 16 tests |
| `feat(nozzle): keep a nozzle with an open meter reading in place` | `READING_OPEN` on removal and tank change + 1 test |
| `feat(api): expose shifts and meter readings` | Controller, wiring + 8 controller/HTTP tests |
| `test(reading): verify meter readings against PostgreSQL` | 5 opt-in tests: seeded shifts, generated columns, constraints, concurrent opens, pin and correction |
| `docs(java): add Phase 11C Core Java concepts` | `docs/CORE_JAVA_CONCEPTS.md` |
| `docs: update plan, API docs, database design, architecture, progress and changelog for Phase 11C` | This file and related docs |

Acceptance criteria: all met (refined before starting). The 63 PostgreSQL tests are opt-in and
were not run here.

## Phase 11D — Nozzle maintenance ✅

| Commit | Functionality |
|--------|---------------|
| `feat(db): add nozzle_maintenance_logs table` | `V12`, `MaintenanceType`, `MaintenanceStatus` state machine + 3 enum/migration tests |
| `feat(maintenance): add NozzleMaintenanceLog entity and its repositories` | Entity, restorer, summary record, JDBC + in-memory repositories + 6 entity/repository tests |
| `feat(maintenance): manage nozzle maintenance lifecycle and summaries` | Service, DTOs, clock-aware validators, business-zone date summaries + 7 validator/service tests |
| `feat(nozzle): guard nozzles with open maintenance` | `hasOpenMaintenance`, `MAINTENANCE_OPEN` on nozzle delete/status + 1 service test |
| `feat(api): expose nozzle maintenance endpoints` | `NozzleMaintenanceController`, `ApplicationContext` wiring + 6 controller/HTTP/wiring tests |
| `test(maintenance): verify nozzle maintenance against PostgreSQL` | 4 opt-in tests: SQL summaries vs Java, V12 checks, concurrent starts, nozzle/reading guards |
| `docs(java): add Phase 11D Core Java concepts` | `docs/CORE_JAVA_CONCEPTS.md` |
| `docs: update plan, API docs, database design, architecture, progress and changelog for Phase 11D` | This file and related docs |

Acceptance criteria: all met (refined before starting; see DEVELOPMENT_PLAN.md). Local unit/controller/HTTP suite passed (828 executed, 0 failures); the 67 opt-in PostgreSQL tests (`PPMS_TEST_DB_URL` unset here) were compiled and skipped.

## Phase 12A — Suppliers & purchase orders ✅

| Commit | Functionality |
|--------|---------------|
| `feat(db): add suppliers, purchase_orders and purchase_order_items tables` | `V13`, four purchasing permissions, `SupplierStatus`, `PurchaseOrderStatus` + 2 enum/migration tests |
| `feat(purchasing): add Supplier entity and repository` | `Supplier`, restorer, JDBC + in-memory repositories, `findByIdsIncludingDeleted` + 4 tests |
| `feat(purchasing): add PurchaseOrder, PurchaseOrderItem and repository` | `PurchaseOrder`, `PurchaseOrderItem`, batch insert/load, sequence PO numbers + 4 tests |
| `feat(purchasing): manage suppliers and purchase orders in services` | `SupplierService`, `PurchaseOrderService`, DTOs, mappers, nested validators + 7 tests |
| `feat(api): expose suppliers and purchase orders` | `SupplierController`, `PurchaseOrderController`, `ApplicationContext` wiring + 7 controller/HTTP tests |
| `test(purchasing): verify suppliers and purchase orders against PostgreSQL` | 4 opt-in tests: one-to-many batch SQL, V13 constraints, concurrent supplier creates, create-vs-delete lock race |
| `docs(java): add Phase 12A Core Java concepts` | `docs/CORE_JAVA_CONCEPTS.md` |
| `docs: update plan, API docs, database design, architecture, progress and changelog for Phase 12A` | This file and related docs |

Acceptance criteria: all met (refined before starting; see DEVELOPMENT_PLAN.md). Local unit/controller/HTTP suite passed (852 executed, 0 failures); the 71 opt-in PostgreSQL tests (`PPMS_TEST_DB_URL` unset here) were compiled and skipped.

## Phase 12B — Fuel purchases ✅

| Commit | Functionality |
|--------|---------------|
| `feat(db): add fuel_purchases table and widen stock ledger for purchases` | `V14`, `PaymentStatus` transitions, `StockMovementType.PURCHASE`, `PURCHASE_RECEIVE` & `PURCHASE_PAYMENT_MANAGE` + 1 new enum test |
| `feat(tank): support reference links on stock ledger movements` | `referenceType`/`referenceId` on `StockMovement`, `StockLedgerRepository`, mapper, JDBC & fake + 1 entity test |
| `feat(purchasing): add FuelPurchase entity, PO delivery tracking and repository` | `FuelPurchase`, restorer, `PurchaseOrder.markReceived`, JDBC & fake repositories + 3 entity/repository tests |
| `feat(purchasing): receive fuel deliveries and manage payment status` | `FuelPurchaseService`, clock-aware validators, DTOs, mapper, multi-table transactions + 6 validator/service tests |
| `feat(api): expose fuel purchase endpoints` | `FuelPurchaseController`, `ApplicationContext` wiring + 4 controller/HTTP tests |
| `test(purchasing): verify fuel purchases and stock receipts against PostgreSQL` | 3 opt-in tests: multi-table delivery/PO completion, V14 constraints & ledger-failure rollback, concurrent capacity races |
| `docs(java): add Phase 12B Core Java concepts` | `docs/CORE_JAVA_CONCEPTS.md` |
| `docs: update plan, API docs, database design, architecture, progress and changelog for Phase 12B` | This file and related docs |

Acceptance criteria: all met (refined before starting; see DEVELOPMENT_PLAN.md). Local unit/controller/HTTP suite passed (867 executed, 0 failures); the 74 opt-in PostgreSQL tests (`PPMS_TEST_DB_URL` unset here) were compiled and skipped.

## Phase 13A–13C — Sales, payments, receipts, cancellation & concurrency ✅

| Commit | Functionality |
|--------|---------------|
| `feat(db): add customers, sales, sale_items and payments tables` | `V15`, `SaleStatus`, `PaymentMethod`, `StockMovementType.SALE`/`SALE_REVERSAL`, `SALE_RECORD`/`SALE_READ`/`SALE_READ_ALL`/`SALE_CANCEL` + 1 enum test |
| `feat(sale): add Customer, Sale, SaleItem and Payment entities and repositories` | Entities, restorers, batch JDBC & fake repositories, `summarizeDaily`, `sumCompletedLitresByNozzleShift`, `FuelCategoryRepository.isInUse` + 4 entity/repo tests |
| `feat(sale): add polymorphic payment strategies and POS receipt formatter` | `PaymentStrategy` hierarchy (`CASH`, `UPI`, `CARD`) in `EnumMap`, `PaymentMismatchException` (422), `SaleReceiptFormatter` (`StringBuilder`) + 3 unit tests |
| `feat(sale): implement sales service, idempotency, cancellation and discrepancy reconciliation` | `DefaultSaleService` (ascending `FuelTank` → `FuelNozzle` locks, idempotency + `requestHash`, transient retries, cancellations, audit), `SaleValidators`, `SaleMapper`, `MeterReading` reconciliation + 5 unit tests |
| `feat(api): expose sale, payment, receipt and summary endpoints` | `SaleController`, `ApplicationContext` wiring + 5 controller/HTTP/wiring tests |
| `test(sale): verify sales, idempotency, cancellations and concurrent stock locks against PostgreSQL` | 4 opt-in tests: round trip & discrepancy join, V15 constraints & rollback, 12-thread `CompletableFuture` + `CountDownLatch` stock contention & reverse multi-tank locks, 8-thread concurrent `Idempotency-Key` race |
| `test: align auth and stock-movement tests with Phase 13 permissions and SALE movement type` | Updated `EMPLOYEE` permission expectation and invalid-type check (`type=UNKNOWN`) |
| `docs(java): add Phase 13 Core Java concepts` | `docs/CORE_JAVA_CONCEPTS.md` |
| `docs: update plan, API docs, database design, architecture, progress and changelog for Phase 13` | This file and related docs |

Acceptance criteria: all met (refined before starting; see DEVELOPMENT_PLAN.md). Local unit/controller/HTTP suite passed (885 executed, 0 failures); the 78 opt-in PostgreSQL tests (`PPMS_TEST_DB_URL` unset here) were compiled and skipped.

