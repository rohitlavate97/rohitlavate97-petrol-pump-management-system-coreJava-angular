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
- PostgreSQL in Docker Compose (from Phase 6A).
- The backend still implements CORS middleware (Phase 3B) for tools and direct calls.

### Backend layers

```text
Client (Angular)
   │  HTTP / JSON
Java HttpServer  ── accepts connections, hands exchanges to a worker thread pool
   │
Router           ── matches METHOD + path template, extracts path parameters
   │
Middleware chain ── request id/logging → CORS → rate limit → authentication → authorization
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

There is no DI container. A composition root (`ApplicationContext`, Phase 5) creates
every object once at startup, in dependency order, passing collaborators through
constructors:

```java
DataSource dataSource = DataSourceFactory.create(databaseConfig);
FuelCategoryRepository repository = new JdbcFuelCategoryRepository(dataSource);
FuelCategoryService service = new FuelCategoryServiceImpl(repository, transactionManager);
router.register(new FuelCategoryController(service, jsonMapper));
```

All of these objects are effectively immutable singletons shared by request threads.
