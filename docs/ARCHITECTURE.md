# Architecture

## 1. System architecture

PPMS is a **modular monolith**: one deployable backend process, internally divided into
feature modules with strict layer boundaries. A pump station's load (tens of concurrent
users, a few thousand transactions a day) does not justify microservices; a monolith
keeps transactions local (a sale and its stock deduction commit atomically in one
database transaction) and deployment simple.

### Deployment view (production, Phase 27)

```mermaid
flowchart LR
    U[Browser<br/>Angular SPA] -->|HTTPS| N[Nginx]
    N -->|static files| A[(Angular build<br/>dist/)]
    N -->|/api/* reverse proxy| B[Core Java backend<br/>jdk.httpserver :8080]
    B -->|JDBC via HikariCP| P[(PostgreSQL 16)]
    B -->|SLF4J/Logback| L[[Log files]]
```

- **Nginx** serves the compiled Angular app and proxies `/api/*` to the backend, so the
  browser sees a single origin (no CORS needed in production).
- **Backend** is stateless: all state lives in PostgreSQL. Several instances could run
  behind Nginx if ever needed.
- **PostgreSQL** is the single source of truth; schema is versioned by Flyway.

### Development view

- Angular dev server on `http://localhost:4200` with a proxy config forwarding `/api` to
  `http://localhost:8080`.
- Backend started from IntelliJ or `mvn exec:java`.
- PostgreSQL 16 in Docker Compose (`docker compose up -d`, Phase 6A), bound to localhost only;
  a second database `ppms_test` serves the opt-in integration tests.
- The backend still implements CORS middleware (Phase 3B) for tools and direct calls.

### Backend layers

```text
Client (Angular)
   │  HTTP / JSON
Java HttpServer  ── accepts connections, hands exchanges to a worker thread pool
   │
Global filters   ── request id/logging → CORS → rate limit (run for every request)
   │
Router           ── matches METHOD + path template, extracts path parameters
   │
Route middleware ── authentication → authorization (uses the matched route's rules)
   │
Controller       ── parse + validate DTO, call service, wrap result in ApiResponse
   │
Service          ── business rules, transaction boundaries, orchestration
   │
Repository (DAO) ── parameterized SQL via PreparedStatement, row mapping
   │
JDBC + HikariCP
   │
PostgreSQL
```

### Layer rules

| Layer | May depend on | Must not |
|-------|---------------|----------|
| `server`, `middleware` | `config`, `exception`, `security`, `util` | contain business rules |
| `controller` | `service` interfaces, `dto`, `validation` | touch JDBC or entities' persistence |
| `service` | `repository` interfaces, `entity`, `mapper`, `dto` | import `com.sun.net.httpserver.*` |
| `repository` | `entity`, JDBC | call services or know about HTTP |
| `entity`, `dto` | `enums` | depend on any other layer |

Dependencies point downward only. Services see repository **interfaces**, which keeps
them unit-testable with Mockito and lets the transaction manager wrap them.

### Package organization

Layer packages at the top level (as defined in the master prompt), with a feature
sub-package inside each layer once a module has more than one class:

```text
com.petrolpump.controller.fuel.FuelCategoryController
com.petrolpump.service.fuel.FuelCategoryService
com.petrolpump.repository.fuel.FuelCategoryRepository
com.petrolpump.dto.fuel.CreateFuelCategoryRequest
```

Trade-off: package-by-feature (`com.petrolpump.fuel.*`) gives stronger encapsulation
(package-private classes), while package-by-layer makes the layering visible and
matches the learning goal. We keep package-by-layer and enforce boundaries by review
and the rules table above.

### Wiring without a framework

There is no DI container. A composition root (`ApplicationContext`, Phase 5A) creates
every object once at startup, in dependency order, passing collaborators through
constructors:

```java
DataSource dataSource = manage(DataSourceFactory.create(databaseConfig));   // closed on shutdown
FuelCategoryRepository repository = new JdbcFuelCategoryRepository(dataSource);
FuelCategoryService service = new DefaultFuelCategoryService(repository, transactionManager, clock);
controllers = List.of(new HealthController(healthService), new FuelCategoryController(service));
```

All of these objects are effectively immutable singletons shared by request threads.

### Module anatomy (from Phase 9)

Every feature module follows the same shape, demonstrated end to end in
`MapperConventionTest` (Phase 5B):

| Piece | Type | Responsibility |
|-------|------|----------------|
| `XxxController implements Controller` | class | Registers routes; parses (`bodyAs`, `pageRequest`), validates, calls the service, wraps results |
| `XxxService` / `DefaultXxxService` | interface + class | Business rules and transactions; no HTTP types; injected `Clock` (its zone is the business time zone, `app.time-zone`, used to turn calendar dates into instants; data is stored in UTC) |
| `XxxRepository extends CrudRepository<Xxx, Long>` | interface | Persistence contract plus feature queries; JDBC implementation |
| `Xxx extends BaseEntity` | class | Mutable domain object with identity; copy constructor |
| `CreateXxxRequest`, `UpdateXxxRequest`, `XxxResponse` | records | Immutable API payloads |
| `XxxMapper` | final class, static pure methods | `toEntity`, `applyUpdate`, `toResponse` — no I/O, no validation |
| `XxxValidators` | constants | One `Validator<T>` per request type |
| `SortFields` constant | value | Sortable API fields → columns, default order |

## 2. Why Java HttpServer instead of Spring Boot

The primary objective of this project is Core Java mastery. Spring Boot is excellent in
production, but it hides exactly the mechanics this project is meant to teach:
dispatching, routing, (de)serialization, dependency wiring, transactions and security
filters. Building them by hand once makes every framework afterwards easier to
understand, debug and explain in interviews.

`com.sun.net.httpserver` (module `jdk.httpserver`) is a **supported, exported JDK API**,
not an internal class: it ships with every JDK since Java 6 and is stable.

### What Spring would do, and what we build instead

| Spring Boot feature | Our implementation | Phase |
|---------------------|--------------------|-------|
| Embedded Tomcat | `HttpServer` + `ExecutorService` worker pool | 2 |
| `@RequestMapping` / `DispatcherServlet` | `Router` with method + path templates | 3A |
| Servlet filters / `HandlerInterceptor` | Middleware chain | 3B |
| `@ControllerAdvice` | Central exception → HTTP status mapper | 3B |
| `HttpMessageConverter` (Jackson) | `JsonMapper` wrapping Jackson `ObjectMapper` | 4A |
| Bean Validation (`@Valid`) | Hand-written validators | 4B |
| `ApplicationContext` / `@Autowired` | Manual composition root, constructor injection | 5 |
| `application.yml` + `@ConfigurationProperties` | `ApplicationProperties` + config records | 1A |
| Spring Data / JPA | JDBC repositories with `PreparedStatement` | 6B |
| `@Transactional` | `TransactionManager` with commit/rollback and a thread-bound connection | 6B |
| Spring Security | JWT authentication + role/permission middleware | 7B, 8 |

### Honest trade-offs

| Aspect | HttpServer approach | Spring Boot |
|--------|--------------------|-------------|
| Learning value | Every mechanism is visible | Mechanisms are hidden |
| Code volume | More infrastructure code to write and test | Very little |
| Ecosystem | Libraries chosen individually | Integrated starters |
| Performance | Fine for this load; blocking I/O, one thread per in-flight request | Tuned Tomcat/Netty |
| Production hardening | We must add timeouts, limits, headers ourselves (Phase 26) | Mostly built in |

Java 21 **virtual threads** fit this model well: blocking JDBC calls become cheap if the
server's executor is `Executors.newVirtualThreadPerTaskExecutor()`. Phase 2 starts with a
bounded platform-thread pool (to learn `ThreadPoolExecutor`) and compares both.

## 3. Backend request lifecycle

Example: `POST /api/v1/sales` (record a fuel sale).

```mermaid
sequenceDiagram
    autonumber
    participant C as Client
    participant S as HttpServer
    participant W as Worker thread
    participant F as Global filters
    participant R as Router
    participant MW as Route middleware
    participant H as SaleController
    participant SV as SaleService
    participant TX as TransactionManager
    participant RP as Repositories
    participant DB as PostgreSQL

    C->>S: HTTP request
    S->>W: dispatch HttpExchange to executor
    W->>F: request id, logging, CORS, rate limit
    F->>R: resolve METHOD + path
    R->>MW: matched route + path params
    MW->>H: authenticated, authorized request
    H->>H: parse JSON into DTO, validate
    H->>SV: recordSale(command, principal)
    SV->>TX: inTransaction(...)
    TX->>DB: BEGIN (connection from HikariCP)
    SV->>RP: lock tank row, insert sale, items, payments, ledger
    RP->>DB: SELECT ... FOR UPDATE / INSERT / UPDATE
    TX->>DB: COMMIT (or ROLLBACK on exception)
    SV-->>H: SaleResponse
    H-->>W: ApiResponse 201
    W-->>C: JSON response, exchange closed
```

Step by step:

1. **Accept.** The `HttpServer` dispatcher thread accepts the TCP connection and parses
   the request line and headers into an `HttpExchange`.
2. **Dispatch.** The exchange is handed to the configured `Executor`; from here on one
   worker thread owns the request. The dispatcher is never blocked by business work.
3. **Single entry handler.** One root `HttpHandler` bound to `/` receives every request.
   (Registering one `HttpContext` per endpoint would scatter routing logic and cannot
   express path parameters.)
4. **Global middleware** runs for every request, before routing (implemented in Phase 3B,
   outermost first):
   1. *Request context* — accept a well-formed `X-Request-Id` or generate one, put it in the
      logging MDC, echo it, and write the access-log line with the final status.
   2. *Security headers* — `nosniff`, `X-Frame-Options`, CSP, `Cache-Control: no-store` on
      every response, errors included.
   3. *CORS* — answer preflight requests immediately; add CORS headers for allowed origins.
   4. *Rate limiting* (Phase 26) — reject floods with `429`.

   Below the global middleware sits the **exception boundary**: any exception thrown by
   routing, route middleware or a handler is converted by the `ExceptionMapper` into an error
   response *there*, so it still travels back out through the global middleware and gets the
   request id and headers.
5. **Routing.** The router matches HTTP method and path template
   (`/api/v1/sales/{id}`) and extracts path parameters. Unknown path → `404`; known path
   with the wrong method → `405` with an `Allow` header. Each route carries metadata:
   public or protected, and the permission it requires.
6. **Route middleware** uses that metadata:
   1. *Authentication* (implemented in 7D) — routes are authenticated unless registered as
      public; verify `Authorization: Bearer <JWT>` and attach the `AuthenticatedUser`;
      otherwise `401`.
   2. *Authorization* (implemented in 8A) — check the route's required permission against
      the permissions of the principal's roles (`RolePermissions`); otherwise `403`.

   Routing runs before authentication on purpose: authorization needs to know *which*
   route was hit. A side effect is that an unauthenticated call to a non-existent URL
   gets `404` rather than `401`, which is acceptable here.
7. **Controller.** Reads the body (size-limited), deserializes JSON into an immutable
   request DTO, validates it (`400`/`422` with field errors), and calls the service.
8. **Service.** Applies business rules and opens a transaction through the
   `TransactionManager`, which binds one pooled connection to the current thread.
9. **Repositories.** Execute parameterized SQL on that connection. Every stock change
   (stock adjustments since 10C, purchase receipts and sales later) locks the tank row with
   `SELECT ... FOR UPDATE` before the stock is checked and changed, and appends the ledger
   row with the new balance in the same transaction - concurrent changes to one tank queue
   up instead of overwriting each other.
10. **Commit / rollback.** Success commits; any exception rolls back, so a sale is never
   saved without its stock deduction (or vice versa). The connection returns to the pool.
11. **Response.** The service result is mapped to a response DTO, wrapped in the
     `ApiResponse` envelope, serialized to JSON and written with the right status and
    `Content-Type`. The exchange is always closed in a `finally`/try-with-resources.
12. **Errors.** Any exception escaping the controller is caught by the central exception
    handler, mapped to a status code and an `ErrorResponse`, and logged. Stack traces are
    logged server-side only, never sent to the client.
13. **Completion log.** Method, path, status and duration are logged with the request id.

### Exception to status mapping

| Exception (Phases 3B–8) | Status | Error code |
|-------------------------|--------|------------|
| `BadRequestException` (bad JSON, bad parameter type) | 400 | `BAD_REQUEST` |
| `ValidationException` | 422 | `VALIDATION_FAILED` |
| `UnauthenticatedException` / `TokenExpiredException` | 401 | `UNAUTHENTICATED` / `TOKEN_EXPIRED` |
| `AccessDeniedException` | 403 | `ACCESS_DENIED` |
| `ResourceNotFoundException` / `RouteNotFoundException` | 404 | `RESOURCE_NOT_FOUND` / `ROUTE_NOT_FOUND` |
| `MethodNotAllowedException` (adds `Allow`) | 405 | `METHOD_NOT_ALLOWED` |
| `PayloadTooLargeException` | 413 | `PAYLOAD_TOO_LARGE` |
| `DuplicateResourceException` (unique violation) | 409 | `DUPLICATE_RESOURCE` |
| `BusinessRuleException` (e.g. insufficient stock) | 409 | rule-specific, e.g. `INSUFFICIENT_STOCK` |
| `RateLimitExceededException` | 429 | `RATE_LIMITED` |
| `NotImplementedException` (unknown HTTP method) | 501 | `NOT_IMPLEMENTED` |
| Anything else | 500 | `INTERNAL_ERROR` (generic message only) |

All of these extend `ApiException`; the mapping lives in one place, `server/ExceptionMapper`.

### Threading model

- **Dispatcher thread** (owned by `HttpServer`): accepts and parses only.
- **Worker pool** (`server.thread-pool-size`): one thread per in-flight request.
  Requests share no mutable state; per-request data lives in local variables and
  the request context object.
- **Shared singletons** (controllers, services, repositories, `ObjectMapper`) are
  stateless or immutable and therefore thread-safe without locks.
- **Database pool** (HikariCP): sized at or below the worker pool, since each worker
  holds at most one connection at a time. Keeping the pool smaller than the worker
  count makes excess requests wait for a connection instead of overloading PostgreSQL.
- **Shutdown:** the JVM shutdown hook stops accepting connections, gives in-flight
  requests `server.shutdown-grace-seconds` to finish, shuts down the executor, then
  closes the connection pool.

## 4. Frontend–backend communication

### Contract

- **Transport:** REST over HTTP(S), JSON bodies, UTF-8.
- **Base path:** `/api/v1`. Breaking changes would go to `/api/v2`.
- **Envelope:** every response uses `ApiResponse` (success) or `ErrorResponse` (failure);
  see [API_DOCUMENTATION.md](API_DOCUMENTATION.md).
- **Money and quantities** are JSON numbers produced from `BigDecimal` on the server.
  The frontend only displays them; totals, taxes and stock are always computed by the
  backend, so JavaScript floating-point rounding can never change a stored amount.
- **Dates:** ISO-8601 — `2026-11-16` for dates, `2026-11-16T10:00:00+05:30` for instants.
- **Correlation:** the backend returns `X-Request-Id`; the frontend shows it on error
  screens so a user-reported problem can be found in the logs.

### Angular side (Phases 21–24)

| Concern | Angular mechanism |
|---------|-------------------|
| HTTP calls | One `HttpClient`-based service per feature (`FuelCategoryApi`, ...) |
| Attach access token | Functional `HttpInterceptor` adds `Authorization: Bearer ...` |
| Expired token | Interceptor catches `401 TOKEN_EXPIRED`, refreshes once, replays the request |
| Error display | Error interceptor maps `ErrorResponse.code` to user messages / form field errors |
| Route protection | `CanActivate` guards using the user's roles |
| State | Signals for view state, RxJS for request streams |

### Authentication flow

```mermaid
sequenceDiagram
    autonumber
    participant UI as Angular app
    participant API as Backend
    participant DB as PostgreSQL

    UI->>API: POST /auth/login {username, password}
    API->>DB: load user, verify BCrypt hash
    API->>DB: store hashed refresh token
    API-->>UI: 200 {accessToken (15 min)} + Set-Cookie refreshToken (HttpOnly)
    UI->>API: GET /fuel-categories (Authorization: Bearer accessToken)
    API-->>UI: 200 data
    Note over UI,API: ...access token expires...
    UI->>API: GET /sales (expired token)
    API-->>UI: 401 TOKEN_EXPIRED
    UI->>API: POST /auth/refresh (cookie sent automatically)
    API->>DB: validate and rotate refresh token
    API-->>UI: 200 new accessToken + new refresh cookie
    UI->>API: retry GET /sales
    API-->>UI: 200 data
    UI->>API: POST /auth/logout
    API->>DB: revoke refresh token
    API-->>UI: 204, cookie cleared
```

Token storage decisions (detailed in Phase 7):

- **Access token** — short-lived JWT, kept **in memory** (an Angular signal), never in
  `localStorage`, so an XSS bug cannot read a long-lived credential from storage.
- **Refresh token** — opaque random value in an `HttpOnly; Secure; SameSite=Strict`
  cookie scoped to `/api/v1/auth`. Only its SHA-256 hash is stored in the database.
  Each refresh **rotates** it; reuse of an old token revokes the whole token family.
- A page reload calls `/auth/refresh` to obtain a new access token silently.

### CORS

- Production: same origin via Nginx — CORS is not exercised.
- Development: the Angular proxy makes calls same-origin as well.
- The backend's CORS middleware still allows a configurable origin list (never `*`
  together with credentials) for Postman, mobile clients or a split deployment.

## 5. Target project directory structure

The complete layout once all phases are done. Items marked ✔ exist today.

```text
petrol-pump-management-system/
├── README.md, DEVELOPMENT_PLAN.md, PROGRESS.md, CHANGELOG.md   ✔
├── docker-compose.yml                         ✔ (6A: PostgreSQL; 27: full stack)
├── docker/postgres/init/                      ✔ creates the ppms_test database
├── docs/
│   ├── ARCHITECTURE.md                        ✔
│   ├── DATABASE_DESIGN.md                     ✔
│   ├── API_DOCUMENTATION.md                   ✔
│   ├── CORE_JAVA_CONCEPTS.md                  ✔
│   ├── DEPLOYMENT.md                          (27)
│   └── postman/ppms.postman_collection.json   (28)
├── backend/
│   ├── pom.xml                                ✔
│   ├── Dockerfile                             (27)
│   ├── .env.example                           ✔
│   └── src/
│       ├── main/
│       │   ├── java/com/petrolpump/
│       │   │   ├── PetrolPumpApplication.java          ✔ entry point
│       │   │   ├── ApplicationContext.java             ✔ (5A) composition root
│       │   │   ├── config/       ApplicationProperties ✔, ServerConfig ✔, ApplicationInfo ✔,
│       │   │   │                 CorsConfig ✔ (3B), DatabaseConfig ✔ (6A), SecurityConfig ✔ (7A; JWT settings 7C)
│       │   │   ├── database/     Database ✔, DatabaseFactory ✔, PostgresDatabaseFactory ✔,
│       │   │   │                 HikariPools ✔, FlywayMigrator ✔ (6A)
│       │   │   ├── server/       HttpServerApplication ✔, ServerExecutors ✔, NamedThreadFactory ✔,
│       │   │   │                 RootHandler ✔ (2); Router ✔, Route ✔, RouteMatch ✔,
│       │   │   │                 PathTemplate ✔, RequestPath ✔, QueryParameters ✔, HttpMethod ✔,
│       │   │   │                 RequestHandler ✔, ServerRequest ✔, ServerResponse ✔ (3A);
│       │   │   │                 AttributeKey ✔, Middleware ✔, MiddlewareChain ✔, HttpPipeline ✔,
│       │   │   │                 ExceptionMapper ✔ (3B); ResponseWriter ✔ (4A)
│       │   │   ├── middleware/   RequestContextMiddleware ✔, SecurityHeadersMiddleware ✔, AuthenticationMiddleware ✔ (7D), AuthorizationMiddleware ✔ (8A),
│       │   │   │                 CorsMiddleware ✔ (3B),
│       │   │   │                 AuthenticationMiddleware (7B), AuthorizationMiddleware (8),
│       │   │   │                 RateLimitMiddleware (26)
│       │   │   ├── controller/   Controller ✔, health/ ✔ (5A), auth/ ✔ (7B–7F), user/ ✔ (8B), fuel/ ✔ (9), tank/ ✔ (10A–10C), dispenser/ ✔ (11A), nozzle/ ✔ (11B), reading/ ✔ (11C), maintenance/ ✔ (11D), purchasing/ ✔ (12A–12B), sale/ ✔ (13A–13C),
│       │   │   │                 employee/, attendance/, leave/, feedback/, expense/,
│       │   │   │                 dashboard/, report/
│       │   │   ├── service/      health/ ✔ (5A), auth/ ✔, audit/ ✔, RequestMetadata ✔ (7B), user/ ✔ (7D, 8B), bootstrap/ ✔ (8B); ...
│       │   │   ├── repository/   CrudRepository ✔ (5B); feature sub-packages +
│       │   │   │                 jdbc/: JdbcTemplate ✔, RowMapper ✔, Columns ✔, SqlParameters ✔,
│       │   │   │                 ConnectionProvider ✔, SqlExceptionTranslator ✔ (6B); TransactionManager ✔,
│       │   │   │                 PageSql ✔ (6C)
│       │   │   ├── entity/       BaseEntity ✔ (5B), User ✔ (7A); FuelCategory, FuelTank, Sale, Employee, ...
│       │   │   ├── paging/       Sort ✔, PageRequest ✔, Page ✔, SortFields ✔ (5B)
│       │   │   ├── dto/          ApiResponse ✔, ErrorResponse ✔, PageResponse ✔, health/ ✔ (4A) + per feature
│       │   │   ├── mapper/       per-feature entity <-> DTO mappers
│       │   │   ├── validation/   FieldError ✔ (3B); Rule ✔, Rules ✔, DomainRules ✔, Validator ✔,
│       │   │   │                 ValidationResult ✔ (4B)
│       │   │   ├── exception/    ConfigurationException ✔, ApiException ✔ and subclasses ✔:
│       │   │   │                 BadRequest, ResourceNotFound, RouteNotFound, MethodNotAllowed,
│       │   │   │                 DuplicateResource, BusinessRule, Unauthenticated, TokenExpired,
│       │   │   │                 AccessDenied, Validation, PayloadTooLarge, NotImplemented
│       │   │   ├── security/     PasswordHasher ✔, PasswordPolicy ✔ (7A); JwtService ✔, AuthenticatedUser ✔ (7C);
│       │   │   │                 OpaqueTokens ✔ (7E)
│       │   │   ├── scheduling/   ScheduledTasks ✔, TokenCleanupJob ✔ (7F)
│       │   │   ├── util/         EnumParser ✔, JsonCodec ✔ (4A), DateTimeUtils
│       │   │   ├── enums/        Environment ✔, ExecutorType ✔, RoleCode ✔, UserStatus ✔, Permission, SaleStatus,
│       │   │   │                 PaymentMethod, LeaveStatus, ...
│       │   │   └── constants/    AppConstants ✔, HttpHeaders, ErrorCodes
│       │   └── resources/
│       │       ├── application.properties    ✔
│       │       ├── logback.xml               ✔
│       │       └── db/migration/             V1__baseline.sql ✔ ... (one file per module phase)
│       └── test/
│           ├── java/com/petrolpump/          unit, HTTP integration, DB integration,
│           │                                 concurrency tests (mirrors main packages)
│           └── resources/                    ✔ fixtures, logback-test.xml
└── frontend/                                  (21+)
    ├── angular.json, package.json, tailwind.config.js, proxy.conf.json
    ├── Dockerfile, nginx.conf                 (27)
    └── src/app/
        ├── core/        guards/, interceptors/, services/, models/
        ├── shared/      components/, directives/, pipes/
        ├── features/    dashboard/, authentication/, fuel-categories/, fuel-tanks/,
        │                dispensers/, purchases/, sales/, employees/, attendance/,
        │                leaves/, feedback/, complaints/, expenses/, reports/, profile/
        ├── layouts/     admin-layout/, employee-layout/, customer-layout/
        ├── app.config.ts
        └── app.routes.ts
```
