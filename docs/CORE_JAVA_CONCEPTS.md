# Core Java Concepts Reference

A running reference of the Core Java concepts used in this project: what each one is,
where it appears in the code, common mistakes, and interview questions. New sections
are added at the end of every phase.

---

## Phase 1A — Scaffold, configuration and bootstrap

### Records and compact constructors
**What:** `record ServerConfig(String host, int port, ...)` declares an immutable data
carrier. The compiler generates the canonical constructor, accessors (`port()`, not
`getPort()`), `equals`, `hashCode` and `toString`. All fields are `private final`.

**Where:** `ApplicationInfo`, `ServerConfig`.

**Why here:** configuration must not change after startup, and value equality makes
tests trivial (`assertEquals(new ServerConfig(...), config)`).

**Compact constructor:** `public ServerConfig { ... }` runs validation before the fields
are assigned, so an invalid `ServerConfig` can never exist ("make illegal states
unrepresentable").

**Common mistakes:** assuming records are deeply immutable — a record holding a
`List` can still have that list mutated unless you copy it (`List.copyOf`) in the
compact constructor; trying to declare extra instance fields (not allowed).

**Interview questions**
1. What does the compiler generate for a record? Can a record extend a class? *(No — it implicitly extends `java.lang.Record`; it can implement interfaces.)*
2. Compact vs canonical constructor — what is the difference?
3. Are records suitable as JPA entities? Why not? *(No no-arg constructor, final fields, value-based equality.)*

### Enums with behavior
**What:** `Environment { DEV, TEST, PROD }` is a closed set of singleton instances.
Enums can have fields, methods (`isProduction()`) and static factories (`fromValue`).

**Why `fromValue` instead of `valueOf`:** `Enum.valueOf` is case-sensitive and throws a
bare `IllegalArgumentException`. Our lookup normalizes input and reports the allowed
values as a `ConfigurationException`.

**Common mistakes:** persisting `ordinal()` (breaks when constants are reordered —
persist `name()` instead); comparing enums with `equals` is fine but `==` is idiomatic
and null-safe on the left.

**Interview questions**
1. Why is an enum the best way to implement a singleton? *(Serialization- and reflection-safe.)*
2. What does `values()` return and does it allocate each time? *(A new array clone on each call.)*
3. Why is `Locale.ROOT` used with `toUpperCase`? *(Turkish locale: `"i".toUpperCase()` is `"İ"`.)*

### Immutability and defensive copies
**What:** `ApplicationProperties` stores `Map.copyOf(values)`. The copy is unmodifiable
and detached from the caller's map, so later changes by the caller cannot leak in.

**Thread safety:** an immutable object whose fields are `final` is safely published
and can be shared between request threads without synchronization (Phase 2+).

**Common mistakes:** `Collections.unmodifiableMap(map)` is only a *view* — changes to the
backing map are still visible. `Map.copyOf` makes a real copy and rejects `null`s.

**Interview questions**
1. How do you design an immutable class? *(final class, private final fields, no setters, defensive copies in and out.)*
2. `Collections.unmodifiableList` vs `List.copyOf` vs `List.of`?
3. Why is `String` immutable and what does that enable? *(String pool, caching hash codes, thread safety, security.)*

### Optional
**What:** `get(key)` returns `Optional<String>`, making "may be absent" explicit in the
signature. Typed getters chain `map(...)`, `filter(...)`, `orElse(...)`, `orElseThrow(...)`.

**Common mistakes:** using `Optional` for fields or method parameters; calling `get()`
without checking; `orElse(expensiveCall())` evaluates eagerly — use `orElseGet` when
the default is costly.

**Interview questions**
1. `orElse` vs `orElseGet` — when does it matter?
2. Why shouldn't `Optional` be serialized or used as a field?

### Exceptions: checked vs unchecked, custom exceptions
**What:** `ConfigurationException extends RuntimeException`. Configuration errors are
not recoverable at runtime, so callers shouldn't be forced to declare them. The single
catch is in `main`, which logs a readable message and exits with status 1 (fail fast).
`IOException` from reading the file is wrapped with the original as *cause*, so the root
cause is never lost. `@Serial serialVersionUID` is declared because `Throwable` is `Serializable`.

**Interview questions**
1. When would you choose a checked exception over an unchecked one?
2. What is exception chaining and why pass the cause?
3. What happens to an exception thrown inside a `finally` block?

### try-with-resources and classpath resources
**What:** `ApplicationProperties` loads `application.properties` through the
`ClassLoader` (works identically from the IDE, `mvn exec:java`, and a packaged jar,
unlike a file path). The `Reader` is declared in `try (...)`, so `close()` is called
automatically even when `Properties.load` throws. The stream is read as UTF-8
explicitly — never rely on the platform default charset (Windows historically used
Cp1252).

**Interview questions**
1. What interface must a resource implement to be used in try-with-resources? *(`AutoCloseable`.)*
2. What are suppressed exceptions? *(If both the body and `close()` throw, the `close()` exception is attached via `getSuppressed()`.)*
3. `getResourceAsStream("x")` on a `Class` vs on a `ClassLoader` — path differences?

### StringBuilder
**What:** `toEnvironmentVariableName` builds the env var name character by character
with a pre-sized `StringBuilder` instead of `String` concatenation in a loop (which would
create a new `String` per iteration).

**Interview questions**
1. `StringBuilder` vs `StringBuffer`? *(Buffer is synchronized; Builder is faster for single-threaded use.)*
2. Does the compiler optimize `a + b + c`? *(Yes for a single expression since Java 9 via `invokedynamic`; not across loop iterations.)*

### Switch expressions
**What:** `parseBoolean` uses `switch (...) { case "true" -> true; ... default -> throw ...; }`.
Arrow labels have no fall-through, and the switch yields a value.
Strictness matters: `Boolean.parseBoolean("ture")` silently returns `false`.

### Static factory methods and constants holders
**What:** `ApplicationProperties.load()`, `ServerConfig.from(...)`,
`PetrolPumpApplication.fromProperties(...)` are named constructors that make intent
clear. `AppConstants` is `final` with a private constructor that throws
`AssertionError`, preventing instantiation even via reflection.

**Interview question:** advantages of static factories over constructors? *(Names, caching, returning subtypes, hiding implementation.)*

### Manual dependency injection
**What:** `PetrolPumpApplication` receives `ApplicationInfo` and `ServerConfig` through
its constructor instead of loading them itself. Tests construct it with in-memory
values — no files, no environment. This is the principle behind Spring's DI, done by
hand; Phase 5 grows it into a small application context.

### Concurrency primer: AtomicBoolean and shutdown hooks
**What:** `Runtime.addShutdownHook(Thread)` registers a thread the JVM runs on normal
exit, Ctrl+C or `SIGTERM` (`docker stop`). `stop()` can therefore run on the hook
thread while another thread is still calling it. `AtomicBoolean.compareAndSet(true, false)`
is a lock-free, atomic check-then-act: exactly one caller wins, so shutdown work runs
once. `startedAt` is `volatile` so a value written by one thread is visible to another.

**Common mistakes:** check-then-act with a plain `boolean` (race condition); assuming
shutdown hooks run on `kill -9` (they do not); slow or blocking work in hooks; relying
on hook ordering (unspecified).

**Interview questions**
1. Why is `if (!running) { running = true; ... }` not thread-safe?
2. `volatile` vs `AtomicBoolean` vs `synchronized` — what does each guarantee?
3. When do shutdown hooks *not* run?

### Logging with a facade (SLF4J)
**What:** code depends only on `org.slf4j.Logger`; Logback is plugged in at runtime.
Parameterized messages (`log.info("Port {}", port)`) avoid building strings when the
level is disabled. Secrets are never logged — `ApplicationProperties.toString()` prints
keys only.

---

## Concept coverage map

| Area | Phases |
|------|--------|
| OOP, SOLID, interfaces, abstract classes, composition | 1A, 3B, 5, 13B |
| Collections (`HashMap`, `TreeMap`, `Deque`, `PriorityQueue`, `ConcurrentHashMap`) | 3A, 7C, 10A, 10B, 10C, 13B |
| Lambdas, functional interfaces, streams, collectors | 3A, 4B, 14, 18, 20A |
| Generics, wildcards, bounded types | 3A, 4A, 6B |
| Exceptions, try-with-resources, I/O, NIO | 1A, 2, 3B, 20B |
| Reflection and annotations | 8 |
| Records, enums, immutability | 1A, 4A, 10C, 11A, 11D, 12A, 12B, 13A, 17 |
| Multithreading, executors, `CompletableFuture`, locks, atomics | 1A, 2, 10C, 11B, 11D, 12B, 13A, 13C, 16B, 19 |
| Date and Time API | 10C, 11A, 11C, 11D, 13A, 15A, 15B, 16A |
| JDBC, transactions, isolation, batching, pooling | 6A, 6B, 10C, 11C, 11D, 12A, 12B, 13A, 13C |

---

## Phase 2 — Core Java HTTP server

### `com.sun.net.httpserver`: HttpServer, HttpHandler, HttpExchange
**What:** `HttpServer.create(address, backlog)` binds a socket; `createContext("/", handler)`
registers a handler for a path prefix; `setExecutor(executor)` decides which threads run
handlers; `start()` launches the internal dispatcher thread. Each request arrives as an
`HttpExchange`: read method, URI, headers and body; set response headers; call
`sendResponseHeaders(status, length)`; write the body; close.

**Where:** `HttpServerApplication`, `RootHandler`, `HttpResponses`, `HealthHandler`.

**Rules that bite:**
- `sendResponseHeaders` must be called exactly once, *before* writing the body.
  Length `> 0` = fixed length, `0` = chunked, `-1` = no body (HEAD, 204).
- The status code cannot change after headers are sent — `RootHandler` checks
  `getResponseCode() != -1` before trying to send a 500.
- Always close the exchange; otherwise the connection is never released.
- Content-Length is in **bytes**: compute it from `json.getBytes(UTF_8).length`, not
  `json.length()` (characters) — `₹` is 1 char but 3 bytes.

**Interview questions**
1. What happens if you don't set an executor on `HttpServer`? *(Handlers run on the single dispatcher thread — one request at a time.)*
2. Why one root context instead of one context per endpoint? *(Prefix matching only, no path parameters, no central error handling.)*
3. What does `server.stop(5)` do? *(Closes the listener immediately, waits up to 5 s for active exchanges, then closes all connections.)*

### ThreadPoolExecutor in depth
**What:** `new ThreadPoolExecutor(core, max, keepAlive, unit, queue, threadFactory, rejectionHandler)`.
Task submission order: (1) fewer than `core` threads → start a thread; (2) otherwise queue
the task; (3) queue full and fewer than `max` threads → start a thread; (4) otherwise
reject. With `core = max`, the pool is fixed and the queue absorbs bursts.

**Rejection policies:** `AbortPolicy` (default, throws `RejectedExecutionException`),
`CallerRunsPolicy` (submitter runs the task — back-pressure), `DiscardPolicy`,
`DiscardOldestPolicy`. We use `CallerRunsPolicy`: the HttpServer dispatcher then runs one
request itself and stops accepting connections meanwhile, so the OS backlog absorbs the
burst instead of memory.

**Why not `Executors.newFixedThreadPool(n)`?** It uses an *unbounded*
`LinkedBlockingQueue` — under sustained overload the queue grows until `OutOfMemoryError`.
`Executors.newCachedThreadPool()` has the opposite problem: unbounded *threads*.

**Interview questions**
1. With core=5, max=10 and an unbounded queue, how many threads will ever exist? *(5 — the queue never fills, so step 3 is never reached.)*
2. `ArrayBlockingQueue` vs `LinkedBlockingQueue` vs `SynchronousQueue`?
3. `execute` vs `submit` — what happens to an exception in each? *(`execute`: reaches the thread's uncaught exception handler; `submit`: captured in the `Future`, silently lost unless `get()` is called.)*

### ThreadFactory and uncaught exception handlers
`NamedThreadFactory` gives workers readable names (`ppms-http-3`) for logs and thread dumps,
and installs an `UncaughtExceptionHandler` so a crashing task is logged instead of printed
to stderr. `AtomicInteger.getAndIncrement()` keeps names unique when threads are created
concurrently.

### Virtual threads (Java 21)
**What:** lightweight threads scheduled by the JVM onto a small pool of *carrier* platform
threads. When a virtual thread blocks on I/O, it unmounts and its carrier runs another one.
Create with `Thread.ofVirtual().name("ppms-vt-", 1).factory()` and
`Executors.newThreadPerTaskExecutor(factory)` — never pool virtual threads.

**Measured here:** 500 requests × 100 ms blocking: platform pool ≈ 3.1 s, virtual ≈ 0.4 s.
See [EXECUTOR_COMPARISON.md](EXECUTOR_COMPARISON.md) for why the default is still the pool.

**Common mistakes:** pooling virtual threads; using them for CPU-bound work (no gain);
blocking inside `synchronized` in Java 21 (pins the carrier; prefer `ReentrantLock`);
heavy `ThreadLocal` use (millions of threads × copies).

**Interview questions**
1. Do virtual threads make code run faster? *(No — they increase concurrency for blocking workloads; CPU-bound code is unchanged.)*
2. What is pinning and when does it occur?
3. Why is pooling virtual threads an anti-pattern?

### Graceful shutdown and interruption
`ServerExecutors.shutdownGracefully`: `shutdown()` (no new tasks) → `awaitTermination(timeout)`
→ `shutdownNow()` (interrupts running tasks). Catching `InterruptedException` and then
calling `Thread.currentThread().interrupt()` **restores the interrupt flag**, so code further
up the stack still knows the thread was asked to stop. Swallowing the exception silently is
a classic bug.

**Interview questions**
1. `shutdown()` vs `shutdownNow()`?
2. Why restore the interrupt status after catching `InterruptedException`?
3. Can `shutdownNow()` stop a thread stuck in a loop that never checks interruption? *(No — interruption is cooperative.)*

### try-with-resources: resources close *before* `catch` runs
Found while writing `RootHandler`: in

```java
try (exchange) { handler.handle(exchange); }
catch (Exception e) { sendError(exchange, 500, ...); }   // exchange is ALREADY closed here
```

the resource is closed when the `try` block exits, *before* the `catch` block executes.
So the 500 could never be sent. The fix is an explicit `try / catch / finally` with
`exchange.close()` in `finally`. `RootHandlerTest.handlerFailure` guards against regressions
(the fake exchange rejects writes after `close()`).

### `synchronized` methods for lifecycle state
`HttpServerApplication.start/stop/port` are `synchronized` on the instance: start and stop
may be called from the main thread and the shutdown-hook thread, and the check-then-act on
the `server` field must be atomic. The lock is uncontended in normal operation, so the
cost is negligible. (`PetrolPumpApplication` uses `AtomicBoolean` because it only guards a
flag; `HttpServerApplication` guards several fields together, which needs a lock.)

### Test concurrency tools
- `CountDownLatch`: the graceful-shutdown test waits until the request has entered the
  handler before calling `stop()`, removing timing guesswork.
- `CompletableFuture.allOf(...)`: waits for 40 async HTTP calls.
- `ConcurrentHashMap.newKeySet()`: thread-safe set of worker names.
- `AtomicInteger.accumulateAndGet(x, Math::max)`: lock-free running maximum.

### `java.net.http.HttpClient`
The JDK HTTP client (Java 11+) used by integration tests: `send` (blocking) and `sendAsync`
(returns `CompletableFuture`). Since Java 21 it is `AutoCloseable`.

### Injecting `Clock`
`HealthHandler` takes a `Clock` instead of calling `Instant.now()`. Production passes
`Clock.systemUTC()`; the test passes a clock it can move forward, so `uptimeSeconds` can be
asserted exactly. The same technique will drive attendance (late check-in) tests.

### Bounded generics: `<E extends Enum<E>>`
`EnumParser.parse(Class<E> type, String value)` works for every enum. The bound guarantees
`type.getEnumConstants()` returns constants and `constant.name()` exists.

### Escaping output (injection safety)
`JsonWriter.quote` escapes `"`, `\` and control characters. Concatenating raw input into
JSON (or SQL, or HTML) lets the input change the document's structure — the same class of
bug as SQL injection. Jackson replaces this helper in Phase 4A.

---

## Phase 3A — Routing

### Sealed interfaces
**What:** `sealed interface X permits A, B, C` fixes the complete set of implementations at
compile time. Used three times in this phase:

| Sealed type | Permitted subtypes | Why |
|-------------|--------------------|-----|
| `PathTemplate.Segment` | `Literal`, `Variable` | A path segment is exactly one of two kinds |
| `ServerResponse.ResponseBody` | `SuccessBody`, `ErrorBody`, `EmptyBody` | The writer must handle every body kind |
| `RouteMatch` | `Found`, `MethodNotAllowed`, `NotFound` | Resolution has exactly three outcomes |

Compared with an `enum`, each case carries its own data (`Found` holds the route and path
params; `MethodNotAllowed` holds the allowed methods). Compared with an open interface,
the compiler knows every case, which enables exhaustive `switch`.

**Interview questions**
1. What may a permitted subclass of a sealed type be? *(`final`, `sealed`, or `non-sealed`; records are implicitly final.)*
2. Sealed interface + records vs an enum — when do you choose which? *(Enum: fixed set of singletons with the same shape. Sealed + records: fixed set of cases with different data.)*
3. What does `non-sealed` do? *(Re-opens that branch of the hierarchy to arbitrary subclasses.)*

### Pattern matching for `switch` and record patterns (Java 21)

```java
return switch (router.resolve(method, segments)) {
    case RouteMatch.Found(Route route, Map<String, String> params) -> invoke(route, ...);
    case RouteMatch.MethodNotAllowed notAllowed -> error(405, ...).withHeader("Allow", notAllowed.allowHeader());
    case RouteMatch.NotFound() -> error(404, ...);
};
```

- **Type patterns** (`case RouteMatch.MethodNotAllowed notAllowed`) test the type and bind a variable.
- **Record patterns** (`case Found(Route route, Map<...> params)`) also *deconstruct* the
  record into its components.
- **Exhaustiveness:** because `RouteMatch` is sealed, no `default` is needed. Adding a fourth
  outcome makes every such `switch` fail to compile until it handles the new case — the
  compiler finds all the places to update.
- `instanceof` supports the same patterns: `a instanceof Literal(String left)` in
  `PathTemplate.compareTo`.

**Common mistake:** adding `default ->` to a switch over a sealed type. It compiles, but it
silently swallows future cases and throws away the exhaustiveness check.

### Records as immutable value types, with "withers"
`ServerResponse` is a record whose compact constructor validates (status range, 204 has no
body) and defensively copies headers (`Map.copyOf`). `withHeader` returns a *new* record
instead of mutating — the same style as `String.replace` or `LocalDate.plusDays`.

### Comparable and the "consistent with equals" contract
`PathTemplate implements Comparable<PathTemplate>` to sort routes by specificity: at the
first differing segment, a literal sorts before a variable. `compareTo` returns 0 for
`/a/{id}` and `/a/{name}`, while `equals` (template text) says they differ — so the ordering
is **not consistent with equals**. That is legal, but a `TreeSet<PathTemplate>` would treat
the two as duplicates and drop one. The Javadoc says so, and the router uses `List.sort`
(stable) instead of a sorted set.

**Interview questions**
1. What does "consistent with equals" mean, and what breaks when it doesn't hold?
2. Is `List.sort` stable? *(Yes — it is a merge sort (TimSort); equal elements keep their relative order.)*
3. `Comparable` vs `Comparator`? *(Natural ordering inside the class vs external, pluggable orderings, e.g. `Comparator.comparing(Route::template)`.)*

### EnumSet
The 405 `Allow` header is built from an `EnumSet<HttpMethod>`: a bit-vector set that is
compact, fast, and iterates in declaration order. That makes the header stable
(`GET, HEAD, POST`) no matter in which order routes were registered.

### Builder pattern with an immutable product
`Router.builder().get(...).post(...).build()`: the mutable `Builder` collects routes and
validates them (conflict detection at registration); `build()` produces an immutable
`Router` that is shared by all request threads without locks. Same idea as
`HttpClient.newBuilder()` or `StringBuilder` → `String`.

### Functional interfaces and lambdas as handlers
`RequestHandler` has one abstract method, so routes can be lambdas:
`.get("/api/v1/ping", request -> ServerResponse.ok("pong", null))`. It declares
`throws Exception`, so handlers may throw checked exceptions; the root handler catches them.
Note that `java.util.function.Function` could not be used here because its `apply` cannot
throw checked exceptions.

### Collections choices in this phase

| Need | Choice | Why |
|------|--------|-----|
| Query params in arrival order | `LinkedHashMap<String, List<String>>` | Predictable iteration, repeated keys |
| Freeze after parsing | `List.copyOf`, `Collections.unmodifiableMap` | Immutable, shareable |
| Group routes by segment count | `HashMap<Integer, List<Route>>` + `computeIfAbsent` | O(1) lookup of candidates |
| Detect conflicts | `Map.putIfAbsent` returning the existing route | One call checks and inserts |
| Allowed methods | `EnumSet` | Ordered, compact |

### Text processing: URL decoding and regex
- `URLDecoder.decode(s, UTF_8)` implements HTML *form* decoding: `+` becomes a space. That is
  right for query strings but wrong for paths, so `RequestPath` protects literal pluses
  first (`replace("+", "%2B")`).
- **Split first, decode second.** Decoding `a%26b=c` before splitting on `&` would break one
  value into two; decoding `/files/a%2Fb` before splitting on `/` would create an extra segment.
- `String.split("/", -1)`: the `-1` limit keeps trailing empty strings, so `/a//` really
  yields an empty segment instead of silently dropping it.
- `Pattern.compile(...)` is done once in a `static final` field; `Pattern` is immutable and
  thread-safe, while each `Matcher` is per-use and not thread-safe.

### Name shadowing: single-type imports beat same-package classes
Our first names, `HttpRequest`/`HttpResponse`, collided with `java.net.http.HttpRequest`/
`HttpResponse`. In a test in package `com.petrolpump.server` that imported the JDK types,
`HttpResponse.ok(...)` resolved to the **JDK** class, because a single-type import shadows
a class of the same name in the current package. Renaming to `ServerRequest`/
`ServerResponse` removed the trap. (Precedence: single-type import > same package >
on-demand `.*` import.)

### I/O: bounded reads and the "lingering close" problem
- `InputStream.readNBytes(limit + 1)` reads at most `limit + 1` bytes: if more came back
  than the limit, the body is too large — detected without buffering an arbitrarily large
  upload.
- Found by the integration test: when the server rejects a large body *without reading it*
  and closes the connection, unread bytes in the socket make TCP send a **reset**, and the
  client may discard the 413 response it already received. The fix drains (reads and
  discards) a bounded amount — the same idea as Tomcat's `maxSwallowSize`.

**Interview questions**
1. Why is reading a request body fully into memory dangerous, and how do you bound it?
2. What is a TCP reset and when does closing a socket cause one?

---

## Phase 3B — Middleware and error handling

### Chain of responsibility with lambdas
`MiddlewareChain.proceed(index, ...)` hands each middleware a `Next` built from a lambda that
captures `index + 1`. Each middleware decides whether to call `next.proceed(...)` (continue),
skip it (short-circuit, e.g. CORS preflight) or wrap it (timing, MDC, adding headers on the way
back). This is the same model as Servlet filters, Spring `HandlerInterceptor`/`OncePerRequestFilter`,
and Express/Koa middleware.

**Interview questions**
1. How does a filter modify the response if responses are immutable? *(It returns a modified copy — `withHeader` — up the chain.)*
2. Why does middleware order matter? *(The outermost sees everything below it; e.g. the access log must be outside the exception boundary to log the final status.)*

### Exception design: one hierarchy, one mapper
- **Unchecked** (`RuntimeException`) so exceptions cross lambdas, interfaces and layers without
  polluting every signature.
- **Each subclass fixes its status and code** (`ResourceNotFoundException` → 404
  `RESOURCE_NOT_FOUND`); throwing code states *what* happened, never *how to respond*.
- **One `ExceptionMapper`** decides the HTTP response (the role of `@ControllerAdvice`).
- **Exception boundary placement:** mapping happens *inside* the global middleware, so error
  responses still get the request id, security and CORS headers.
- **No leaks:** unknown exceptions become a generic 500; details go only to the log, tagged
  with the request id the user sees.

### Pattern matching over a class hierarchy: dominance and guards

```java
return switch (failure) {
    case ValidationException e -> ...;                       // most specific first
    case MethodNotAllowedException e -> ...;
    case UnauthenticatedException e -> ...;                  // also catches TokenExpiredException
    case ApiException e when e.status() >= 500 -> ...;       // guarded pattern
    case ApiException e -> ...;
    default -> ...;                                          // Throwable is not sealed
};
```

- Cases are tested top to bottom. Putting `case ApiException e` before
  `case ValidationException e` is a **compile error** ("dominated by a preceding case label").
- `when` adds a boolean guard to a pattern.
- `default` is required here because `Throwable` is not sealed (contrast with `RouteMatch`).

### Typesafe heterogeneous container
`ServerRequest` stores attributes in `Map<AttributeKey<?>, Object>`. The generic key carries
the value's `Class<T>`, so `attribute(AttributeKey<T>)` returns `Optional<T>` and
`key.type().cast(value)` guarantees the stored type at runtime (Effective Java, item 33).
Callers never cast.

### ThreadLocal and the MDC
SLF4J's MDC (Mapped Diagnostic Context) is a `ThreadLocal<Map<String, String>>`. Logback reads
it for `%X{requestId}`, so every log line written on that thread during the request carries the
id — without passing it through every method.

- **Leak risk:** pooled threads are reused; a value not removed would appear on the next,
  unrelated request. `MDC.putCloseable(...)` in try-with-resources removes it in every case
  (test `mdcCleanedOnFailure`).
- **Doesn't cross threads:** work submitted to another executor sees an empty MDC unless the
  context is copied (`MDC.getCopyOfContextMap()` / `setContextMap()`).
- **Virtual threads** support `ThreadLocal`, but millions of them each holding large maps cost
  memory; Java 21 previews `ScopedValue` as the long-term replacement.
- `@SuppressWarnings("try")`: `-Xlint:try` flags a try-with-resources variable never used in the
  block; here holding the scope *is* the purpose.

### Input validation as a security control
The incoming `X-Request-Id` ends up in logs. Without validation, a value containing line
breaks could forge log entries (**log injection**), and a huge value bloats every line. A strict
allow-list regex (`[A-Za-z0-9._-]{1,64}`) is safer than trying to escape bad characters. (The
JDK's `Headers` class already rejects a bare CRLF, but the obsolete folded form `CRLF + space`
can still arrive.)

### CORS in one paragraph
Browsers block a page on origin A from reading responses from origin B unless B opts in with
`Access-Control-Allow-Origin`. For non-simple requests (JSON body, `Authorization` header,
PUT/PATCH/DELETE) the browser first sends a **preflight** `OPTIONS` request with
`Access-Control-Request-Method/Headers`. Rules implemented: exact origin allow-list, echo the
origin (never `*` with credentials), `Vary: Origin` for caches, and `Max-Age` to cache
preflights. CORS is **not** authentication: non-browser clients ignore it, so every endpoint
still needs real access control (Phases 7–8).

**Interview questions**
1. Why can't `Access-Control-Allow-Origin: *` be combined with credentials?
2. Which requests trigger a preflight?
3. Does CORS protect the server from `curl`? *(No — it protects browser users from malicious pages.)*

### Security response headers
`nosniff`, `X-Frame-Options: DENY`, a deny-all CSP and `Cache-Control: no-store` are cheap
defense-in-depth for an API. HSTS belongs on the TLS-terminating proxy.

---

## Phase 4A — JSON and DTOs

### Jackson in one place
All JSON goes through `util/JsonCodec`, which owns a single configured `ObjectMapper`.
`ObjectMapper` is **thread-safe after configuration** and expensive to build (it caches
serializers per type), so one instance is created at startup and shared by every request
thread — never `new ObjectMapper()` per request. Keeping Jackson behind one class also means
a library upgrade or a change of JSON library touches one file.

Configuration choices and why:

| Setting | Effect | Why |
|---------|--------|-----|
| `JavaTimeModule` + `WRITE_DATES_AS_TIMESTAMPS` off | `"2026-11-16"`, `"2026-11-16T10:00:00+05:30"` | Readable, unambiguous, matches the API contract |
| `ADJUST_DATES_TO_CONTEXT_TIME_ZONE` off | Incoming offsets are kept | Otherwise `+05:30` would be silently converted to UTC |
| `FAIL_ON_UNKNOWN_PROPERTIES` | `"pricePerLiter"` (typo) → 400 | Silent ignoring causes lost data that nobody notices |
| `FAIL_ON_NULL_FOR_PRIMITIVES` | `null` into `int` → 400 | Otherwise it becomes `0` silently |
| `ACCEPT_FLOAT_AS_INT` off | `1.5` into `int` → 400 | Otherwise truncated to `1` |
| `FAIL_ON_TRAILING_TOKENS` | `{} {}` → 400 | The whole body must be one JSON value |
| `USE_BIG_DECIMAL_FOR_FLOATS`, `WRITE_BIGDECIMAL_AS_PLAIN` | Exact decimals, `1000` not `1E+3` | Money and litres |

**Interview questions**
1. Is `ObjectMapper` thread-safe? *(Yes once configured; reconfiguring it while in use is not.)*
2. Why might `FAIL_ON_UNKNOWN_PROPERTIES` be disabled in some systems? *(Forward compatibility with newer producers. We accept the trade-off because our API and client ship together.)*
3. What is Jackson's default treatment of polymorphic types, and why is "default typing" dangerous? *(Off by default; enabling it for untrusted input led to deserialization gadget CVEs.)*

### Records as DTOs (with Jackson)
Jackson 2.12+ binds JSON to records through the canonical constructor and serializes their
components. DTOs are therefore immutable, have value equality (handy in tests), and need no
boilerplate. Prefer wrapper types (`Integer`, `BigDecimal`) for request fields: a missing
field becomes `null`, which validation (Phase 4B) reports, instead of a silent `0`.

### Generic records and type erasure
`ApiResponse<T>` and `PageResponse<T>` are generic records. At runtime the type parameter is
erased; Jackson serializes `data` by its **runtime** class, so no type information is needed
for output. For *input*, erasure matters: `readValue(json, ApiResponse.class)` cannot know
what `T` is — you need a `TypeReference<ApiResponse<FuelCategory>>() {}`, an anonymous
subclass whose generic superclass keeps the type argument (super type token).

**Interview questions**
1. What is type erasure, and how do frameworks recover generic types at runtime? *(Signatures of fields, methods and superclasses keep them; `TypeReference` uses the superclass trick.)*
2. Can you write `new T()` or `T.class` in Java? Why not?

### PECS: `Function<? super T, ? extends R>`
`PageResponse.map` accepts any function that can *consume* a `T` (so its parameter may be a
supertype: **consumer super**) and *produces* some `R` (its result may be a subtype:
**producer extends**). A mapper written for `Object` or returning a subclass of `R` still fits.
The same rule explains `Collections.copy(List<? super T> dest, List<? extends T> src)`.

### BigDecimal essentials
- `new BigDecimal("105.50")` keeps scale 2; `equals` compares value **and** scale
  (`105.5` ≠ `105.50`), `compareTo` compares value only. Use `compareTo` for business
  comparisons and `equals` in tests that pin the representation.
- Multiplication adds scales (`3 + 2 = 5`); division needs an explicit scale and
  `RoundingMode`, or it throws for non-terminating results (`1 / 3`).
- `double` cannot represent most decimal fractions: `0.1 + 0.2 == 0.30000000000000004`.
  Some products happen to print cleanly (`12000.5 * 92.35` prints `1108246.175`), which is
  exactly why the bug hides until a total is off by a paisa.

### Validate before you compute
`PageResponse.of` first computed `ceilDiv(totalItems, size)` and only then let the record's
constructor validate `size`. With `size = 0`, the caller got `ArithmeticException: / by zero`
instead of a clear `IllegalArgumentException`. Fail-fast checks belong before the first use.

### Never echo library error messages
Jackson's messages are precise but contain Java class names and internal hints
(`Cannot deserialize value of type 'com.petrolpump...'`). `JsonCodec` builds its own message
from the error kind and the JSON path (`items[0].quantity`), and keeps Jackson's exception as
the cause for the logs.

### Avoiding name clashes (again)
Our JSON class is `JsonCodec`, not `JsonMapper`, because
`com.fasterxml.jackson.databind.json.JsonMapper` is imported in the same file. Same lesson as
`ServerRequest` vs `java.net.http.HttpRequest` in Phase 3A.

---

## Phase 4B — Validation

### Functional composition
`Rule<T>` is a functional interface (`Optional<String> check(T)`), so rules are lambdas and
method references, and `and(...)` is a **default method** returning a new lambda that
short-circuits. This is the same pattern as `Predicate.and`, `Comparator.thenComparing`
and `Function.andThen`: behaviour composed from small values instead of class hierarchies.

**Interview questions**
1. Why can an interface with default methods still be a functional interface? *(Only abstract methods count; it has exactly one.)*
2. How is `Rule.and` different from `Predicate.and`? *(It carries a message and returns the first failure, not just a boolean.)*

### Wildcards in practice (PECS everywhere)

| Signature | Why the wildcard |
|-----------|------------------|
| `Rule<T>.and(Rule<? super T> next)` | A rule *consumes* values: a `Rule<Object>` can check a `String` |
| `field(name, Function<? super T, ? extends F> getter, Rule<? super F>... rules)` | The getter consumes `T` and produces `F`; rules consume `F` |
| `each(name, Function<..., ? extends Collection<? extends E>>, Validator<? super E>)` | A `List<SaleItem>` is a producer of `E`; the validator consumes `E` |
| `Rules.notEmpty(): Rule<Collection<?>>` | Fits any `List<X>` field because `Collection<?>` is a supertype of `List<X>` |
| `<C extends Comparable<? super C>> min(C)` | Accepts types that inherit `compareTo` from a supertype |

### `@SafeVarargs` and heap pollution
`field(..., Rule<? super F>... rules)` has a **generic varargs** parameter. Java implements
varargs with an array, and arrays of generic types can't be created safely (they are not
reifiable). So the compiler warns about *possible heap pollution* at every call site.
`@SafeVarargs` is the author's promise that the method only reads the array:
- It is only allowed on `static`, `final` or `private` methods (which can't be overridden by
  code that would break the promise), hence `public final <F> Builder<T> field(...)`.
- `-Xlint:varargs` partially *checks* the promise. Passing the array to any other method,
  even `List.of(rules)` or a private helper, counts as letting it escape. The copy loop must
  live inside the annotated method.

**Interview questions**
1. What is heap pollution? *(A variable of a parameterized type refers to an object that is not of that type, e.g. via an unchecked cast through an array.)*
2. Why can't you write `new List<String>[10]`?
3. Why is `@SafeVarargs` not allowed on overridable methods?

### Unicode-aware length
`"😀".length()` is **2**: `String.length()` counts UTF-16 `char`s, and characters outside the
Basic Multilingual Plane are surrogate pairs. Users (and PostgreSQL's `VARCHAR(n)`) count
code points, so `Rules.length` uses `codePointCount`. (Grapheme clusters such as flags or
emoji with skin tones are longer still; code points are the right unit for a DB limit.)

### `BigDecimal` details used by the rules
- `signum()` for sign checks: `0.000` is zero regardless of scale.
- `compareTo` for bounds (`100.000` is not greater than `100`), `equals` would say they differ.
- `stripTrailingZeros().scale()` for "decimal places as the user meant them": `105.50` has 1
  significant decimal; `1E+3` has a negative scale.

### Clock-based rules
`Rules.notInFuture(clock)` asks for "today" from an injected `Clock` with a zone. "Today" is a
time-zone question: at 04:30 UTC it is already the 16th in India. Tests pin the date, and the
station's zone (from configuration) decides business dates.

### A checksum algorithm: Luhn mod 36 (GSTIN)
Each of the first 14 characters maps to 0-35 and is multiplied alternately by 1 and 2; each
product contributes `product / 36 + product % 36` (its base-36 digit sum); the check character
makes the total divisible by 36. Like the Luhn check on card numbers, it detects every
single-character error. The test proves that exhaustively: all 14 × 35 = 490 one-character
typos of the sample GSTIN are rejected.

### Validate everything, report everything
Rules for one field stop at the first failure (one clear message), but the validator continues
with the other fields, so the client receives **all** problems in one 422 response. This is a
better user experience and fewer round trips than failing fast on the first field.

### 400 vs 422
- **400 Bad Request:** we could not understand the request (malformed JSON, wrong type, unknown field).
- **422 Unprocessable Content:** we understood it, but the values break rules (blank name, negative price).

The split lets a client tell "my code is sending the wrong shape" from "the user typed something invalid".

### Never echo secrets
`sensitiveField` reports the problem but stores `rejectedValue = null`: error responses are shown
in UIs, logged by proxies and copied into bug reports.

---

## Phase 5A — Application wiring (SOLID, DI, composition root, test doubles)

### Dependency injection without a framework
Every component receives its collaborators through its **constructor** and stores them in
`final` fields. Nothing reaches out for a dependency (no `new` of a collaborator inside a
service, no static singletons, no service locator). Benefits:
- dependencies are visible in the signature and can't be forgotten (`Objects.requireNonNull`);
- objects are immutable after construction and therefore thread-safe to share;
- tests pass a mock or fake instead of the real thing.

### Composition root
`ApplicationContext` is the *only* place where the object graph is assembled, in dependency
order: configuration → infrastructure (clock, JSON) → services → controllers → router →
pipeline → HTTP server. This is what Spring's container does with `@Component` and
`@Autowired`, made explicit. Trade-off: more lines in one class; in return, no reflection,
no hidden magic, and startup failures point at a concrete line.

**Interview questions**
1. Constructor vs setter vs field injection — which and why? *(Constructor: mandatory, immutable, testable; field injection hides dependencies and needs reflection.)*
2. What is the difference between DI and a service locator? *(DI pushes dependencies in; a locator lets classes pull them, hiding the dependency graph.)*
3. How would you detect a circular dependency here? *(It can't compile: with constructor injection, A needs a built B and vice versa — the cycle surfaces immediately and must be redesigned.)*

### SOLID in this phase

| Principle | Where |
|-----------|-------|
| **S**ingle responsibility | `PetrolPumpApplication` = lifecycle; `ApplicationContext` = wiring; `HealthController` = HTTP; `DefaultHealthService` = health logic |
| **O**pen/closed | New modules add a `Controller`; new checks add a `HealthIndicator` — existing classes stay unchanged |
| **L**iskov substitution | Any `HealthIndicator` or `HealthService` implementation (real, fake, mock) is usable wherever the interface is expected |
| **I**nterface segregation | `Controller` has one method; `HealthIndicator` two; clients depend on nothing they don't use |
| **D**ependency inversion | `HealthController` depends on the `HealthService` *interface*; the context decides the implementation |

### Composition over inheritance; strategy pattern
`DefaultHealthService` *has* a list of `HealthIndicator`s instead of subclasses per check.
Each indicator is a strategy for "how to check one component"; the service composes them.
Adding the database check in Phase 6A is a new class plus one line in the context.

### Resource management: LIFO close, suppressed exceptions
`ApplicationContext.manage(resource)` pushes onto an `ArrayDeque`; `close()` pops (reverse
creation order), so a component is closed before what it depends on — the same order
try-with-resources uses for multiple resources. If several `close()` calls fail, the first
becomes the thrown exception and the others are attached with `addSuppressed`, so nothing is
lost and every resource is still attempted. If the constructor fails half-way, the resources
already opened are closed before the exception propagates.

`ArrayDeque` vs `Stack`: `Stack` extends `Vector` (synchronized, legacy); `ArrayDeque` is the
recommended stack/queue implementation.

### Definite assignment of `final` fields
`ApplicationContext`'s `final` fields are assigned inside `try`, and the `catch` always
rethrows. The compiler accepts this: after the statement, every path that completes normally
has assigned each field exactly once.

### Explicit lifecycle states
`PetrolPumpApplication` uses `AtomicReference<State>` with `NEW → RUNNING → STOPPED` and
`compareAndSet` for each transition. A boolean couldn't express "stopped, must not restart";
a state enum makes illegal transitions explicit and thread-safe.

### Test doubles: dummy, stub, fake, mock, spy

| Kind | What it does | Here |
|------|--------------|------|
| Stub | Returns canned answers | `when(service.health()).thenReturn(up)` |
| Mock | Stub + verifies interactions | `verify(service).health(); verifyNoMoreInteractions(service)` |
| Fake | Simplified working implementation | `FakeHttpExchange`, the in-memory repository (Phase 5B) |
| Spy | Wraps a real object, records calls | not needed yet |

Guidelines: mock what you *own* and what sits at a boundary (services, indicators); prefer
fakes for data structures you'd otherwise stub method by method; verify interactions only when
the interaction *is* the behaviour (e.g. "each indicator checked exactly once").
Mockito 5 uses an inline mock maker attached as a Java agent; JDK 21 warns about dynamic agent
loading unless `-XX:+EnableDynamicAgentLoading` is set (done in surefire's `argLine`).

### Jackson and record accessors: a subtle contract risk
A `boolean isUp()` helper on the `HealthResponse` record would have been treated by Jackson as a
bean getter and serialized as an extra `"up"` field, silently changing the API. DTOs carry data
only; logic belongs in the service or controller.

---

## Phase 5B — Domain and persistence abstractions

### The `equals`/`hashCode` contract for entities
The contract: equal objects must have equal hash codes, and both must stay stable while the
object sits in a hash-based collection. Entities make this hard because their id is `null`
until saved and then gets a value.

| Strategy | Problem |
|----------|---------|
| Default (`Object` identity) | Two loads of the same row are "different" |
| All fields | Changing a field breaks set membership; two rows with equal data become "equal" |
| Id only, hash from id | Hash changes when the id is assigned → entity lost inside a `HashSet` |
| **Id equality, constant hash per class** (chosen) | Correct and stable; cost: same-class entities share a bucket — fine for small collections |

`BaseEntity` also makes both methods `final` (subclasses can't break the contract) and uses
`getClass() != other.getClass()` rather than `instanceof`, so `a.equals(b)` and
`b.equals(a)` always agree (symmetry), even across a class hierarchy.

**Interview questions**
1. What breaks if you override `equals` but not `hashCode`?
2. Why is a mutable field in `hashCode` dangerous for objects stored in a `HashSet`?
3. `getClass()` vs `instanceof` in `equals`? *(`instanceof` allows subclass equality but risks asymmetry; `getClass()` is strict. Proxy-based ORMs push the other way; we have no proxies.)*

### Abstract class vs interface
- `BaseEntity` is an **abstract class**: it holds state (id, timestamps) and enforces invariants
  (id assigned once, update not before create).
- `CrudRepository` is an **interface**: pure contract, several implementations (JDBC, in-memory),
  and a class can implement many interfaces.
- Since Java 8, interfaces can have `default` methods — but still no instance fields, which
  is why state-carrying bases stay abstract classes.

### Generic interfaces with two type parameters
`CrudRepository<T, ID>` is parameterized by entity and key type; `InMemoryRepository<T extends
BaseEntity> implements CrudRepository<T, Long>` fixes `ID` and **bounds** `T` so it may call
`assignId`, `isNew`, `id()`. Bounded type parameters give generic code access to the bound's methods.

### Comparators: composition, reversal, nulls, stability
- `Comparator.comparing(getter, Comparator.nullsLast(Comparator.naturalOrder()))` — null-safe.
- `reversed()` for DESC; `thenComparing(...)` for secondary orders.
- An explicit **tie-break on id**: without it, rows with equal sort keys may come back in any
  order, so an item could appear on two pages or on none.
- `Stream.sorted` is stable, `List.sort` too (TimSort) — but stability only preserves *input*
  order, which for a `ConcurrentHashMap` is arbitrary. Hence the explicit id tie-break.

### Concurrency building blocks in the in-memory repository
- `AtomicLong.incrementAndGet()`: lock-free unique ids (the test proves 2000 concurrent
  inserts yield exactly ids 1..2000).
- `ConcurrentHashMap.computeIfPresent`: "exists? then replace" as **one atomic step** per key —
  no window for a concurrent delete between the check and the write.
- Snapshot (`List.copyOf(store.values())`) before paging: the page and its total are computed
  from one consistent view, even while other threads write.
- `CountDownLatch` as a **start gate** in the test: all threads begin together, maximising
  contention instead of running one after another.

### Defensive copies of mutable objects
The repository stores and returns **copies** (via the entity's copy constructor). Without them,
a caller mutating an entity would change "the database" without calling `save` — the opposite of
how JDBC behaves, which would make tests pass that later fail in production.

### Integer overflow in paging
`page * size` in `int` overflows silently: `Integer.MAX_VALUE * 100` is negative.
`PageRequest.offset()` computes `(long) page * size` — the cast must happen **before** the
multiplication.

### SQL identifiers can't be bind parameters
`PreparedStatement` parameters (`?`) protect *values*. Table and column names in `ORDER BY` are
part of the SQL text, so user input must never reach them. `SortFields` maps whitelisted API
names to column names that were validated as plain identifiers at startup; nothing from the
request is ever concatenated into SQL.

### Mapper convention
One `XxxMapper` per feature: a final class with static, pure methods (`toEntity`,
`applyUpdate`, `toResponse`). No I/O, no validation, no lookups — those belong to validators
and services. Mapping is explicit code rather than reflection (no MapStruct/ModelMapper):
greppable, debuggable and refactor-safe.

---

## Phase 6A — PostgreSQL, connection pooling, migrations

### JDBC is a set of interfaces
`javax.sql.DataSource`, `java.sql.Connection`, `PreparedStatement`, `ResultSet` are
**interfaces** in the JDK; the PostgreSQL driver supplies the implementations at runtime (it
registers itself through `ServiceLoader` via `META-INF/services/java.sql.Driver`). That is why:
- the driver is a `runtime`-scope Maven dependency — our code never imports it;
- tests can mock `DataSource` and `Connection` with Mockito and need no database.

**`DataSource` vs `DriverManager`:** `DriverManager.getConnection(url, user, pw)` opens a new
physical connection every time. A `DataSource` hides *how* connections are obtained — here from
a pool — so callers don't change when the pool does.

### Connection pooling (HikariCP)
Opening a PostgreSQL connection costs a TCP handshake, possibly TLS, authentication and a
server-side process — tens of milliseconds. The pool opens connections once and lends them out;
`connection.close()` on a pooled connection **returns** it rather than closing it. Hence the rule:
*every* borrowed connection is closed in try-with-resources — a leak is a connection the pool
never gets back, and after `maximumPoolSize` leaks every request waits `connectionTimeout` and fails.
`DatabaseHealthIndicatorTest` verifies the close on every path.

Settings that matter: `maximumPoolSize` (≤ HTTP worker threads: each worker holds at most one),
`connectionTimeout` (how long a caller waits for a free connection), `maxLifetime` (recycle before
firewalls/servers cut idle connections), `initializationFailTimeout > 0` (connect at startup:
**fail fast**).

**Interview questions**
1. Why not open a connection per request? Why not one shared connection for all threads? *(Cost; and `Connection` is not safe for concurrent use — transactions are per connection.)*
2. How do you size a pool? *(Small: roughly cores × 2 on the DB side; more connections than the DB can run in parallel only adds contention.)*
3. What happens when the pool is exhausted?

### Fail fast at startup
A wrong URL, password or broken migration should stop the application with a clear message, not
surface as a 500 on the first request an hour later. `PostgresDatabaseFactory` turns low-level
errors into `DatabaseStartupException` with what to check (`docker compose up -d`,
`PPMS_DB_PASSWORD`); `main` logs it and exits with status 1. If the pool opened but migration
failed, the pool is closed before rethrowing (close failures are kept with `addSuppressed`).

### Schema migrations (Flyway)
- Versioned files `V<n>__<description>.sql`, applied in order, each once.
- `flyway_schema_history` stores each applied file's **checksum**: editing an applied migration
  makes startup fail — schema history is immutable; fixes are new versions.
- PostgreSQL supports **transactional DDL**: a failing migration rolls back completely.
- `cleanDisabled(true)`: the "drop everything" command is unreachable from the application.
- A database-free unit test guards names and contiguous versions — a file named `V2_users.sql`
  (one underscore) is otherwise easy to miss.

**Decision recorded:** the design document originally planned an `updated_at` trigger in V1. It
was dropped: timestamps are set in Java from the injected `Clock` (`BaseEntity.markUpdated`), so
tests control time and there is one source of truth; a trigger would silently overwrite the
application's value with the database server's clock.

### Secrets in configuration
- No password in `application.properties` (the key exists but is empty); it comes from
  `PPMS_DB_PASSWORD`, and a missing value fails with a hint.
- **A record's generated `toString()` prints every component** — including a password.
  `DatabaseConfig` overrides it and a test asserts the password never appears.
- `char[]` instead of `String` for passwords (so they can be wiped) is classic advice, but JDBC
  drivers and HikariCP take `String`, so the practical defences are: don't log, don't commit,
  don't echo in errors.

### `AutoCloseable.close()` and `InterruptedException`
`-Xlint:try` warns when a resource's `close()` is declared `throws Exception`, because that
includes `InterruptedException`, and try-with-resources would swallow the interrupt.
`Database.close()` declares no checked exception, wraps failures, and re-asserts the interrupt
flag (`Thread.currentThread().interrupt()`).

### Dependency inversion for infrastructure
`ApplicationContext` depends on the `DatabaseFactory` interface; production passes
`PostgresDatabaseFactory`, tests pass `TestDatabases.healthy()` (mocked JDBC). The startup
*sequence* (open → migrate → close on failure) is tested with lambdas injected in place of
HikariCP and Flyway — the logic with real decisions is tested without the infrastructure.

### Conditional integration tests
`@EnabledIfEnvironmentVariable(named = "PPMS_TEST_DB_URL", ...)` runs the PostgreSQL tests only
where a database is available; everywhere else they are reported as skipped. Unit tests stay
fast and portable; integration tests stay real.

### A test that passes for the wrong reason is worse than none
While wiring the context, a test named "closes the database when wiring fails afterwards" turned
out to fail *before* the database was opened — so it passed without exercising the close. It was
removed rather than kept as false assurance. Check that a test fails when the behaviour it
protects is broken.

---

## Phase 6B — JDBC foundation

### Resource discipline in one place
Every JDBC call needs the same choreography: acquire a connection, prepare a statement, bind,
execute, read, close the `ResultSet`, close the `PreparedStatement`, release the connection —
on success *and* on every failure path. `JdbcTemplate.execute` implements it once; repositories
only supply SQL, parameters and a `RowMapper`. This is the **Template Method** idea expressed
with lambdas (the callbacks are private functional interfaces), and the same thing Spring's
`JdbcTemplate` does.

- Statement and result set: try-with-resources (closed in reverse order, even on exceptions).
- Connection: released in `finally`, because 6C's transactions must *not* close it — release
  is delegated to the `ConnectionProvider`.
- If release fails after a failure, it becomes a **suppressed** exception of the original, so
  the root cause is never hidden.

**Interview questions**
1. What happens to a pooled connection you forget to close? *(It is never returned; the pool runs dry and every request waits for `connectionTimeout`.)*
2. In what order does try-with-resources close multiple resources? *(Reverse declaration order.)*
3. Statement vs PreparedStatement? *(Prepared: parameters bound separately — no injection, plan reuse, correct typing.)*

### SQL injection: why parameters make it impossible
With `PreparedStatement`, the SQL text and the values travel separately; the database never
parses a value as SQL. The integration test stores `x'); DROP TABLE jdbc_it_items; --` as a
plain string and the table survives. Identifiers (table/column names) cannot be parameters —
that's what the `SortFields` whitelist (5B) is for.

### Pattern matching `switch` with `case null` (Java 21)
`SqlParameters.bind` dispatches on the runtime type of each value:
```java
switch (value) {
    case null -> statement.setNull(index, Types.NULL);
    case String text -> statement.setString(index, text);
    case BigDecimal decimal -> statement.setBigDecimal(index, decimal);
    case Double ignored -> throw new IllegalArgumentException("use BigDecimal");
    default -> throw new IllegalArgumentException("unsupported type");
}
```
Before Java 21, a `switch` on a `null` selector threw `NullPointerException`; `case null` now
handles it explicitly. Rejecting `Double`/`Float` turns "money as floating point" into a fast,
obvious failure instead of a subtle rounding bug.

### JDBC type traps
- `rs.getLong("x")` returns `0` for SQL `NULL` — check `rs.wasNull()` right after (`Columns.longOrNull`).
- Use JDBC 4.2 `getObject(col, LocalDate.class / OffsetDateTime.class)`; avoid
  `java.sql.Date`/`Timestamp`, which mix in the JVM's default time zone.
- PostgreSQL's driver has no `Instant` mapping: bind `instant.atOffset(UTC)`.
- `TIMESTAMPTZ` stores microseconds; `Instant` has nanoseconds — values with sub-microsecond
  parts would be truncated (the clock-based timestamps we write have at most microseconds on
  Linux; tests use microsecond values).

### Exception translation by SQLSTATE
`SQLException.getSQLState()` is a standard five-character code; the first two characters are
the class (`23` integrity violation, `40` transaction rollback, `08` connection). Translating by
SQLSTATE (not vendor codes or message text) gives a portable, unchecked hierarchy:

| SQLSTATE | Exception | HTTP |
|----------|-----------|------|
| 23505 unique | `DataIntegrityViolationException(UNIQUE)` | 409 `DUPLICATE_RESOURCE` |
| 23503 foreign key | `...(FOREIGN_KEY)` | 409 `RESOURCE_IN_USE` |
| 23514 check, 23P01 exclusion | `...(CHECK/EXCLUSION)` | 409 `CONSTRAINT_VIOLATION` |
| 23502 not null | `...(NOT_NULL)` | 500 (a bug: validation should have caught it) |
| 40001, 40P01, 55P03, 08xxx | `TransientDataAccessException` | 503 + `Retry-After` |
| anything else | `DataAccessException` | 500 |

Constraint and table names are logged but never returned to clients.

**Checked vs unchecked:** `SQLException` is checked, which would force every service method to
declare it. Wrapping it in an unchecked exception at the repository boundary keeps service code
clean while preserving the cause.

### Generated keys
`connection.prepareStatement(sql, new String[] {"id"})` + `getGeneratedKeys()` makes the
PostgreSQL driver append `RETURNING id` — the new id comes back with the insert, with no second
query and no race against concurrent inserts (unlike `SELECT max(id)`).

### Batching
`addBatch()` per parameter set and one `executeBatch()` send many rows in a single round trip.
For 200 calibration rows, that is 1 network round trip instead of 200.

### Mutation testing by hand
To check that the tests really protect "the connection is always released", the release call
was removed temporarily: six tests failed, including the failure paths. A test suite that still
passes when the protected behaviour is broken gives false confidence (see 6A).

### Robust teardown
If `@BeforeEach` fails (database down), `@AfterEach` still runs. A teardown that dereferences
fields set up by `@BeforeEach` must be null-safe — otherwise a `NullPointerException` buries the
real cause.

---

## Phase 6C — Transactions and paged queries

### ThreadLocal as transaction context
A JDBC transaction belongs to one `Connection`. `TransactionManager` stores the transaction's
connection in a `ThreadLocal`, so every repository call on that thread — through `JdbcTemplate`
→ `ConnectionProvider.acquire()` — gets the *same* connection without passing it through every
method signature. This is exactly how Spring's `@Transactional` works under the hood
(`TransactionSynchronizationManager`).

Rules that make it safe:
- `current.remove()` in `finally` — pooled threads are reused; a leftover connection would leak
  into the next, unrelated request (a mutation test removes the line and a test fails).
- Thread confinement: another thread doesn't see the transaction (a test proves it); async work
  inside a transaction runs outside it.
- "Release" inside a transaction is a no-op; the real release happens after commit/rollback.

**Interview questions**
1. How does Spring know which connection belongs to the current transaction? *(Thread-bound resources in a ThreadLocal.)*
2. Why does `@Transactional` not work on a method called from the same class, or on an `@Async` method? *(Proxy bypassed; different thread.)*

### Commit/rollback mechanics
```text
borrow connection → setAutoCommit(false) [+ isolation] → work → commit   (or rollback on any exception)
                  → restore auto-commit and isolation → release
```
- **Restore before release:** the pool hands the connection to the next borrower; it must not
  inherit `autoCommit = false` or a stricter isolation level.
- Catch `RuntimeException | Error` (multi-catch): an `OutOfMemoryError` mid-transaction must
  still roll back.
- Rollback failures become suppressed exceptions of the original failure.
- A bug found in review: "don't roll back twice" was first inferred from the exception type;
  it failed when an outer failure followed a swallowed nested one. An explicit `finished` flag
  replaced the guess, and a dedicated test (verified by re-introducing the bug) protects it.

### Nested transactions and rollback-only
Nested `inTransaction` calls join the outer transaction (Spring's `REQUIRED` propagation). If an
inner call fails, the transaction is marked **rollback-only**: even when the caller catches the
exception and continues, the outer call rolls back and throws, instead of committing half of a
business operation.

### Isolation levels (PostgreSQL)

| Level | Guarantees | Use here |
|-------|------------|----------|
| READ COMMITTED (default) | Each statement sees data committed before it started | Most operations; row locks for read-modify-write |
| REPEATABLE READ | One snapshot for the whole transaction | Consistent reports, page + count |
| SERIALIZABLE | As if transactions ran one at a time; may fail with 40001 → retry | Rarely; complex invariants |

Isolation can't be raised once a transaction has started, so nested calls asking for more throw.
The integration test shows REPEATABLE READ keeping its snapshot while another thread commits,
and READ COMMITTED seeing the new row.

### Lost updates and `SELECT ... FOR UPDATE`
Read-modify-write without a lock: two transactions read stock 100, both write 99 — one litre
disappears. `SELECT ... FOR UPDATE` locks the row until commit; the second transaction waits and
then reads 99. The integration test runs 10 concurrent decrements and requires exactly 90 — the
mechanism the sales module (13A/13C) relies on.

### Overload ambiguity with lambdas
`inTransaction(Supplier<T>)` + `inTransaction(Runnable)` looks convenient, but a lambda like
`() -> repository.save(x)` is both value-compatible (Supplier) and void-compatible (Runnable,
discarding the result) → "reference to inTransaction is ambiguous". The void variant is therefore
named `runInTransaction`. (Same reason `ExecutorService` has `submit(Callable)` and
`submit(Runnable)` but callers sometimes need casts.)

### Paging SQL
- `ORDER BY` columns only from the `SortFields` whitelist; `LIMIT ? OFFSET ?` bound as parameters.
- Explicit `NULLS LAST/FIRST` so the in-memory fake (5B) and PostgreSQL order identically.
- A unique tie-break column (`id`) at the end — otherwise equal values may swap between pages.
- COUNT skipped when a short page proves it's the last (`total = offset + rows`).
- Deep `OFFSET` is O(offset): PostgreSQL still reads and discards the skipped rows. Fine for
  admin screens; keyset ("seek") pagination (`WHERE (sale_time, id) < (?, ?)`) is the fix for
  very large tables.

### Throughput is bounded by the scarcest resource
With JDBC in the picture, throughput ≈ connection-pool size ÷ query time, whether request
handlers run on platform or virtual threads (see `docs/EXECUTOR_COMPARISON.md`). Choosing a
thread model doesn't create database capacity.

---

## Phase 7A — Identity schema and passwords

### Password storage
- **Never** store passwords or reversible encryptions — store a slow, salted hash.
- **Salt:** random bytes stored inside each BCrypt hash, so equal passwords hash differently and
  precomputed (rainbow) tables are useless.
- **Work factor:** BCrypt's cost doubles the computation per +1 (cost 12 ≈ 250 ms). Slow for an
  attacker testing billions of guesses, acceptable for one login. Production refuses cost < 10.
- **Constant-time comparison:** an early-exit `equals` would leak how many leading characters
  matched through response timing.
- **The 72-byte trap:** BCrypt silently ignores input beyond 72 bytes; long passphrases (or
  non-Latin ones: Devanagari is 3 bytes per character) could collide. We hash
  `Base64(SHA-256(password))` — always 44 bytes — with BCrypt. Base64, because raw digests can
  contain `0x00`, which C-style BCrypt implementations treat as end-of-string.
- **Rehash on login:** after raising the cost, old hashes are upgraded when the user next logs in
  (the only moment the plain password is available).

**Interview questions**
1. Why not SHA-256 for passwords? *(Too fast; GPUs compute billions per second.)*
2. Salt vs pepper? *(Salt: per-password, stored with the hash. Pepper: a secret shared key kept outside the database.)*
3. BCrypt vs Argon2? *(Argon2id is memory-hard and the modern recommendation; BCrypt is mature, widely available and still acceptable.)*

### Password policy (NIST SP 800-63B)
Length (12–128) and a common-password check beat composition rules: "one uppercase, one digit,
one symbol" mostly produces `Password1!`. The shipped list is small — a documented limitation;
real systems check breach corpora (e.g. a k-anonymity range API).

### Locale-sensitive string operations
`"INDIRA".toLowerCase()` under a Turkish default locale is `"ındıra"` (dotless ı) — a different
username. Identifiers are normalized with `toLowerCase(Locale.ROOT)`. The test proves it by
switching the default locale to `tr-TR`; without the switch it would pass for the wrong reason.

### Keeping Java and SQL in sync
Enums mirror database CHECK constraints and seed data. A test reads `V2__identity_and_access.sql`
and compares it with `RoleCode`/`UserStatus` — no database needed, and drift fails the build.

### EnumSet for roles
`EnumSet` is a bit-vector: membership checks are a single bit test, iteration follows declaration
order, and it is far smaller than a `HashSet`. The entity exposes it through
`Collections.unmodifiableSet` and copies it deeply in the copy constructor.

### Avoiding N+1 queries
Loading 20 users and then their roles one by one is 21 queries (the classic ORM N+1 problem).
`JdbcUserRepository` aggregates roles per user with `array_agg(r.code)` in one statement;
`java.sql.Array.getArray()` converts the result and `free()` releases driver resources.

### Database-enforced invariants
The application normalizes usernames, and the database **also** enforces it
(`CHECK (username = lower(username))`). Defence in depth: a future import script or manual SQL
cannot create a second, differently-cased "Asha". Partial unique indexes
(`WHERE deleted_at IS NULL`) make soft-deleted accounts release their usernames.

### Test fakes must not be more permissive than production
The in-memory `UserRepository` raises the same unique-constraint error as the database;
otherwise a service test could pass with duplicates that production rejects.

### Process lesson: verify before committing
A commit was once made after a failing run because a shell chain tested `grep`'s exit code,
which succeeds whenever any line matches — including failure lines. The commit was amended, the
check now requires `failed: 0`, and every commit of the phase was re-run individually to prove
none other was affected.

---

## Phase 7B — Registration

### Service orchestration and transaction scope
`DefaultRegistrationService.register` does, in order:
1. normalize the identity, pre-check username and e-mail (friendly 409 in the common case);
2. **hash the password outside the transaction** — BCrypt at cost 12 takes ~250 ms; doing it
   inside would hold a pooled connection idle that long (10 concurrent sign-ups could starve a
   10-connection pool);
3. one short transaction: insert the user and role, write the audit row (both commit or neither).

Rule of thumb: keep transactions short and free of slow CPU work, network calls and user think-time.

### Check-then-act races and the database as the arbiter
Two simultaneous registrations for `asha.k` can both pass `existsByUsername`. The unique index
lets only one insert win; the loser's `DataIntegrityViolationException(UNIQUE, "users_username_key")`
is translated into the same 409. The pre-check is a user-experience optimization; correctness
comes from the constraint. (The same pattern as `ConcurrentHashMap.putIfAbsent` vs `if (!containsKey) put`.)
A test simulates the race; a mutation of the constraint name makes it fail, and the PostgreSQL
integration test pins the real index name.

### Interfaces at the right boundary
- `TransactionOperations` (interface segregation): services need `inTransaction`, not the
  connection-provider methods of `TransactionManager`; tests use `passThrough()`.
- `AuditLogger` lives in the service layer, `JdbcAuditLogger` in the repository layer
  (dependency inversion: the policy owns the abstraction).
- `RequestMetadata`: controllers pass request id and IP to services as a plain record, keeping
  HTTP types out of the service layer.

### Whole-object validation rules
`Validator.objectRule(field, rule)` checks rules spanning several fields — the password policy
needs the username and e-mail — and reports under one field without echoing values.

### Secrets hygiene, end to end
- `RegisterRequest.toString()` masks the password (record default would print it).
- Validation errors for `password` carry `rejectedValue: null`.
- `AuditEvent` refuses keys containing `password`, `secret`, `token` or `hash`.
- The response DTO has no hash field; a test asserts the JSON contains neither the password nor
  `$2a$`.

### Account enumeration trade-off
Saying "e-mail already registered" tells an attacker that an account exists. The usual
mitigation — always answer "check your inbox" and e-mail the owner — needs an e-mail service,
which this project doesn't have. The API therefore reports conflicts explicitly; rate limiting
(Phase 26) limits probing. A documented, deliberate trade-off.

---

## Phase 7C — Login and JWT

### JSON Web Tokens
`base64url(header).base64url(claims).base64url(HMAC-SHA256(header.claims, key))`.
- **Signed, not encrypted:** anyone can read the claims; the signature only proves who issued them
  and that nobody changed them. Tokens carry the user id, username and roles — never secrets.
- **Verification:** signature, `exp` (with 30 s clock skew), `iss`, `aud`. Tests cover a tampered
  payload (role changed to SUPER_ADMIN), a foreign key, foreign issuer/audience, and the classic
  `"alg":"none"` downgrade; a mutation that drops the audience check is caught.
- **Stateless and short-lived:** the server keeps no session; the price is that a stolen access
  token can't be revoked individually — hence 15 minutes, and revocable refresh tokens (7E).
- **Keys:** HS256 needs ≥ 256 bits (RFC 7518); the key comes from `PPMS_JWT_SECRET`, is masked in
  `SecurityConfig.toString()`, and issued tokens are masked in `IssuedToken.toString()`.

**Interview questions**
1. JWT vs server-side sessions — trade-offs? *(No lookup per request and easy scaling vs no instant revocation and larger requests.)*
2. HS256 vs RS256? *(Shared secret vs public/private key: RS256 lets other services verify without being able to issue.)*
3. Where should a browser keep an access token? *(Memory; not localStorage, which any XSS can read.)*

### Not leaking information at login
- **One error for every failure** (`INVALID_CREDENTIALS`): unknown user, wrong password, locked or
  disabled account. The reason goes to the audit log only.
- **Timing:** BCrypt takes ~250 ms; returning early for an unknown username would make "user
  exists" measurable. Unknown users are checked against a dummy hash of the same cost, and
  passwords are verified even for locked accounts.

### Atomic counters in SQL
```sql
UPDATE users
   SET failed_login_attempts = CASE WHEN failed_login_attempts + 1 >= ? THEN 0 ELSE failed_login_attempts + 1 END,
       locked_until          = CASE WHEN failed_login_attempts + 1 >= ? THEN ? ELSE locked_until END
 WHERE id = ?
RETURNING failed_login_attempts, locked_until
```
Read-modify-write in Java (`load, count++, save`) loses increments under concurrency. A single
`UPDATE` is atomic per row; every `SET` expression sees the *old* row; `RETURNING` hands back the
result without a second query. The PostgreSQL test fires eight concurrent failures and requires
eight. The in-memory fake gets the same guarantee with `synchronized`.

### Temporary vs permanent lock-out
A permanent lock after N failures turns the defence into a denial-of-service tool: anyone can lock
any user out by guessing badly. A temporary lock (`locked_until`, 15 minutes) slows guessing to
a crawl while legitimate users recover automatically. Administrative locks remain a separate
status.

### Rehash on login
Raising the BCrypt cost doesn't change stored hashes. At login — the only time the plain password
is known — `needsRehash` detects older costs and the hash is upgraded (computed outside the
transaction).

### Defensive guards catching our own code
The audit guard from 7B rejected a key named `hashUpgraded` while this phase was being written —
the guard is blunt (any key containing "hash"), and that bluntness is intended: renaming a field
is cheap, a secret in an append-only log is not.

### Schema evolution
Adding `locked_until` meant a new migration (`V3__login_lockout.sql`) — applied migrations are
never edited — and renumbering the *planned* later migrations in the design document.

---

## Phase 7D — Authentication middleware

### Secure by default (fail closed)
`Router.Builder.get/post/put/patch/delete` register **authenticated** routes; a route is public
only if registered with `publicGet`/`publicPost`. Forgetting the marker then produces a 401 —
an annoyance caught in testing — instead of an unprotected endpoint — a data leak found by an
attacker. The same principle as "deny by default" in firewalls.

### Route metadata drives middleware
`Route` carries `RouteAccess`; the authentication middleware runs **after routing** (route
middleware) so it can read the matched route. Phase 8 adds the required permission the same way.
The record keeps a 3-argument convenience constructor defaulting to `AUTHENTICATED`, so existing
code stayed source-compatible.

### The principal as a typed request attribute
The verified `AuthenticatedUser` is stored under `AttributeKey<AuthenticatedUser>`;
`Controller.principalOf(request)` reads it. Reading it on a route that isn't authenticated is a
programming error, so it throws `IllegalStateException` (500) rather than returning `null`
or an empty `Optional` that a handler might mishandle.

### Stateless tokens vs current account state
JWT verification needs no database — fast, but a token stays valid until it expires even if the
account is disabled. Endpoints where that matters re-check the database (`/auth/me` rejects
disabled or deleted accounts); short token lifetimes (15 minutes) and revocable refresh tokens
(7E) bound the window everywhere else.

**Interview questions**
1. How do you revoke a JWT before it expires? *(You can't by itself: keep lifetimes short, check state on sensitive operations, or keep a deny-list of `jti`s — which reintroduces server state.)*
2. Where does authentication belong in a request pipeline relative to routing and CORS? *(CORS preflights must succeed without credentials; authentication needs the route to know whether it is public.)*

### Parsing the Authorization header
`Authorization: Bearer <token>` (RFC 6750). The scheme is case-insensitive (RFC 7235), so
`bearer` is accepted; anything else — `Basic`, a missing token, embedded spaces — is a 401. Every
401 carries `WWW-Authenticate: Bearer`, which tells clients how to authenticate.

### Errors must stay readable cross-origin
A browser only exposes a cross-origin response to JavaScript if it carries CORS headers. Because
CORS runs as global middleware *outside* the exception boundary, even 401s carry them, and the
Angular app can show "please log in" instead of an opaque network error. A test pins this.

---

## Phase 7E — Refresh tokens and logout

### Two tokens, two jobs
| | Access token (JWT) | Refresh token |
|--|--------------------|---------------|
| Lifetime | 15 minutes | 7 days |
| Checked | Signature only — no database | Database row on every use |
| Revocable | No (expires) | Yes (logout, reuse detection, account disabled) |
| Where the browser keeps it | Memory (JavaScript) | `HttpOnly` cookie (JavaScript can't read it) |

### Opaque tokens and storing only hashes
Refresh tokens are 256 random bits from `SecureRandom`, Base64url-encoded. The database stores
`SHA-256(token)`: a fast hash suffices because the input is long and random (nothing to brute-
force, unlike passwords), and a leaked table yields no usable tokens.

### Rotation and reuse detection
Every refresh consumes the token and issues a successor in the same *family*. A rotated token
must never return; if it does, two parties hold it — one is a thief — so the **whole family** is
revoked. A stolen token is therefore useful at most until the real user's next refresh.

### Single use under concurrency
`rotate` claims the token with `UPDATE ... SET revoked_at = ? WHERE id = ? AND revoked_at IS NULL`:
PostgreSQL row-locks the row; a concurrent transaction waits, re-checks the condition against the
committed row, and updates nothing. Claim, insert and link run in one transaction, so no reader
ever sees "revoked but not linked". The PostgreSQL test runs eight concurrent rotations and
requires one winner.

**A design fix found by testing:** the first version exposed claim and link as separate
repository calls. Reasoning about the concurrency test showed the in-memory fake (no transactions)
had a window where a revoked-but-unlinked token looked like a logout, making reuse detection
timing-dependent. Making rotation one repository operation removed the window everywhere instead
of papering over it in the test.

**Trade-off:** two browser tabs refreshing at the same instant look like reuse and end the
session. The Angular client (Phase 22) will serialize refreshes — one in flight, others wait.

### Control-flow exceptions done cheaply
`LostRotationRace` signals "rolled back, now revoke the family" from inside a transaction lambda.
It is private, never logged, and constructed with `super(null, null, false, false)` — no stack
trace, no suppression — so throwing it costs almost nothing.

### Cookies as credentials: XSS and CSRF
- `HttpOnly`: invisible to JavaScript — an XSS bug can't exfiltrate the refresh token.
- `Secure`: HTTPS only (configurable for `http://localhost`, refused in production).
- `SameSite=Strict`: browsers don't attach it to requests started by other sites, which defeats
  CSRF against the cookie-authenticated `/refresh` and `/logout`.
- `Path=/api/v1/auth`: the cookie isn't sent with every API call.
- `ResponseCookie` rejects values that could inject attributes (`x; Domain=evil`).

### Idempotent logout
Logout answers 204 whether or not a session existed and always clears the cookie — a client that
retries or double-clicks gets the same result, and the response leaks nothing.

---

## Phase 7F — Passwords and background cleanup

### Password change and reset end every session
Whoever knew the old password may hold a session. After a change or reset, *all* refresh tokens
of the user are revoked — including the caller's — and the cookie is cleared; the user logs in
again with the new password. A test removes the revocation and fails.

### Enumeration-safe "forgot password"
The response is byte-for-byte the same for registered and unknown e-mails (a test compares the
bodies, minus the timestamp). Unknown addresses are not audited either — storing arbitrary input
e-mails would be collecting personal data about people who aren't users. A residual timing
difference (a few ms of database work) remains and is documented; rate limiting (Phase 26) limits probing.

### One-time tokens: check first, consume last
Reset flow: look up the token (no side effect) → load the account → apply the password policy →
hash → **then** consume with `UPDATE ... SET used_at = ? WHERE token_hash = ? AND used_at IS NULL AND expires_at > ?`.
A rejected password doesn't burn the link; two concurrent resets with one link: one wins.
A newer request retires older links (only the newest works). The reset also clears a temporary
lock-out: the owner just proved control of the e-mail address.

### Pluggable delivery (open/closed principle)
`PasswordResetNotifier` is a functional interface; `log` (development) and `disabled` (default)
exist now, an e-mail implementation can be added without touching the flow. Configuration refuses
`log` in production — a reset link in a log file is an account-takeover vector.

### `ScheduledExecutorService` pitfalls
- **A throwing periodic task is silently cancelled.** `scheduleWithFixedDelay` stops all future
  runs after an exception — no log line, nothing. Every task is wrapped to catch, log and carry
  on; a mutation (scheduling the raw task) makes the "runs again after failing" test time out.
- **Fixed delay vs fixed rate:** `scheduleAtFixedRate` keeps the cadence and can queue runs back
  to back after a slow one; `scheduleWithFixedDelay` waits the full interval after each run
  completes — right for maintenance work.
- **Lifecycle:** created by the context, started by the application after the HTTP server,
  closed (graceful `shutdown`, then `shutdownNow` after 5 s) as a managed resource. Daemon thread
  so it can never keep the JVM alive by itself.

**Interview questions**
1. What happens when a `Runnable` scheduled with `scheduleAtFixedRate` throws? *(Subsequent executions are suppressed; the `ScheduledFuture` completes exceptionally.)*
2. `shutdown()` vs `shutdownNow()`? *(Stop accepting work and let running tasks finish vs also interrupt running tasks and drain the queue.)*
3. Why not `Timer`? *(One thread, and an uncaught exception kills the whole `Timer`; `ScheduledExecutorService` is the modern replacement.)*

### Deleting rows that reference each other
Rotated refresh tokens point to their successors (`replaced_by_id`). Deleting expired rows first
clears links *into* the rows being deleted, so the self-referencing foreign key can't block the
delete; the PostgreSQL test deletes a rotation chain whose newest token is still valid.

### Production guards keep catching tests
Twice in Phase 7 a test that boots the application as `prod` failed after a new guard was added
(BCrypt cost, then the https reset URL). That's the guards working; the test was given
production-grade settings rather than the guard being weakened.

---

## Phase 8A — Permissions and authorization

### Roles vs permissions
Routes require a **permission** (`USER_READ`), never a role. Roles are bundles of permissions
defined in one place (`RolePermissions`). Giving managers a new right is one mapping change — not
a search through controllers for `hasRole(MANAGER) || hasRole(ADMIN)`.

### One source of truth, mirrored and checked
The mapping lives in code (`EnumMap<RoleCode, Set<Permission>>` of immutable `EnumSet`s) and is
evaluated per request from the roles in the token — no database lookup. The `role_permissions`
table mirrors it for reporting. Two checks keep them honest:
- a database-free test parses *every* migration and compares seeded rows with the code
  (a grant added only in code fails it);
- an opt-in PostgreSQL test compares what the migrations actually inserted.

The mapping refuses to load (`ExceptionInInitializerError`) if any role is unmapped: a missing
entry would otherwise silently grant nothing — or, worse, be "fixed" by a default that grants too much.

### 401 vs 403, and middleware order
- **401 Unauthorized** (really "unauthenticated"): no valid identity → `AuthenticationMiddleware`.
- **403 Forbidden**: identity known, permission missing → `AuthorizationMiddleware`.
Order matters: authentication must run first. Reversed, the authorization middleware finds no
principal and throws `IllegalStateException` (500) — it fails **closed**, never open; a test
installs them in the wrong order to prove it.

### Contradictions rejected at startup
A route can't be both public and permission-protected; `Route`'s compact constructor throws,
so the mistake surfaces when the router is built, not in production traffic.

### Permissions in the token's world
Permissions derive from the token's roles, so a role change takes effect with the user's next
access token (≤ 15 minutes) — the same stateless trade-off as in 7D. `/auth/me` computes
permissions from the *current* database roles, so the UI is accurate immediately.

**Interview questions**
1. RBAC vs ABAC? *(Role-based: rights via roles. Attribute-based: rules over user/resource/context attributes, e.g. "managers may approve leave in their own station".)*
2. Why check permissions on the server if the UI hides buttons? *(Anyone can call the API directly; the UI is convenience, the server is the security boundary.)*

---

## Phase 8B — User administration

### Business invariants under concurrency: the "last SUPER_ADMIN"
"At least one active SUPER_ADMIN must remain" spans *several rows*: no single-row constraint can
express it. Two SUPER_ADMINs demoting each other at the same moment would each count two, both
succeed, and leave none (write skew — not prevented by READ COMMITTED or even REPEATABLE READ).
The fix: every privileged change first takes `SELECT ... FROM roles WHERE code = 'SUPER_ADMIN' FOR UPDATE`.
That row acts as a mutex; changes run one after another, and the second sees the first's result.
The PostgreSQL test runs exactly that race and requires one success and one refusal.

**Interview questions**
1. What is write skew? *(Two transactions read overlapping data, each writes a different row based on what it read; together they violate an invariant neither violated alone.)*
2. Ways to prevent it? *(Lock a shared row (`FOR UPDATE`), SERIALIZABLE isolation with retry, or a database constraint/trigger when expressible.)*

### Least privilege in the rules, not just the routes
Route permissions answer "may you manage users?"; the service answers "this user?". An ADMIN has
`USER_MANAGE` but can't touch an account that is (or would become) ADMIN/SUPER_ADMIN; no one may
change their own roles or status; removing rights revokes sessions so they take effect at once.
Stale tokens are part of the threat model: a test uses a just-demoted user's still-valid token.

### Bootstrapping the first administrator
The only account that can't be created through the API is created from environment settings at
startup: all four or none, policy-checked, never logged, never promoting an existing account,
ignored once an active SUPER_ADMIN exists, and usable as break-glass recovery if every
SUPER_ADMIN is locked or disabled.

### Escaping user input in LIKE
`?` parameters stop SQL injection, but inside a `LIKE` pattern `%` and `_` are still wildcards:
searching `asha_` would also match `ashaXk`. Wildcards are escaped (`ESCAPE '\'`); the PostgreSQL
test proves `_` matches literally. Mind the layers: one backslash in SQL is `"\\"` in Java.

### `EnumSet.copyOf` gotcha
`EnumSet.copyOf(Collection)` throws `IllegalArgumentException` for an *empty* collection that
isn't an `EnumSet` (it can't infer the enum type). Use `EnumSet.noneOf(Type.class)` + `addAll`.

### Test doubles: Mockito mocks vs proxies vs fakes
- Mockito for interfaces of collaborators (services in controller tests) — which is one reason
  services are interfaces: the stand-in mock library here mocks interfaces only, and it surfaced
  that `UserAdminService` was the odd one out.
- `java.lang.reflect.Proxy` for a tiny JDBC fake ("every query returns one row of 1s") so full
  application lifecycle tests run the bootstrap check without a database. A proxy must return the
  exact boxed type: `Integer 0` for a `short` method throws `ClassCastException`.
- In-memory fakes for repositories, with the same uniqueness and counting rules as the database.

---

## Phase 9 — Fuel categories (first business module)

### `BigDecimal` for money, properly
- **Never `double`:** `0.1 + 0.2 != 0.3` in binary floating point; money needs exact decimals
  (`BigDecimal` in Java, `NUMERIC(10,2)` in PostgreSQL — never `REAL`/`DOUBLE PRECISION`).
- **`equals` vs `compareTo`:** `new BigDecimal("105.5").equals(new BigDecimal("105.50"))` is
  `false` (scale differs); `compareTo` returns 0. Prices are normalized to scale 2 on the way in,
  and "unchanged?" uses `compareTo` — a test re-prices `106.2` as `106.200` and expects a 422.
- **Never round silently:** `setScale(2, RoundingMode.UNNECESSARY)` throws for `105.555` instead
  of quietly charging a different price.
- **JSON:** prices serialize as plain decimals with their scale (`106.20`), not `1.062E2`.

### Append-only history and the lost "old value"
The history row stores old → new. If two price changes run concurrently without a lock, both read
the same current price and both record it as their "old" value — the chain breaks. The service
reads the category with `SELECT ... FOR UPDATE` first; the PostgreSQL test runs eight concurrent
changes and checks every entry's old price equals its predecessor's new price.

### Expression and partial unique indexes
`CREATE UNIQUE INDEX ... ON fuel_categories (lower(name)) WHERE deleted_at IS NULL` makes names
unique ignoring case, among live rows only. The service's pre-checks give friendly 409s; the
index is the arbiter under races — both map to the same response.

### A module's anatomy (the template for the next 30 phases)
Migration (tables + permissions + role mapping, sync-tested) → entity (invariants, normalization)
→ repository interface + JDBC + in-memory fake (same constraints) → service interface + default
implementation (transactions, audit, races) → DTOs, mapper, validators → controller (per-route
permissions) → wiring → unit, HTTP and opt-in PostgreSQL tests → docs.

### Strict inputs
Codes must already be upper case (`PETROL`): identifiers are compared exactly, and silently
rewriting input hides client bugs. `?active=` accepts only `true`/`false` — `?active=yes` is a
400, not "no filter".

---

## Phase 10A — Fuel tanks

### Invariants in two places, on purpose
`0 ≤ stock ≤ capacity` and `0 ≤ threshold < capacity` live in the entity (clear error messages,
caught before any SQL) **and** as named CHECK constraints (nothing — a bug, a script, a manual
`UPDATE` — can break them). The PostgreSQL test bypasses the application with raw SQL and the
database still refuses.

### A ledger as the source of truth
Stock is never just overwritten. Every change is a signed movement in `fuel_stock_transactions`
with the balance after it, written in the same transaction as the tank's `current_stock_litres`
(a fast, lockable copy). Even a tank registered empty gets an `OPENING` row of 0 L, so the ledger
explains every litre from the first day. The double entry is what makes inventory auditable — and
what the inventory report (Phase 20A) will reconcile.

### `BigDecimal` division needs a scale
`stock.multiply(100).divide(capacity)` throws `ArithmeticException` for 1/3 (no exact decimal).
`divide(capacity, 1, RoundingMode.HALF_UP)` states the precision. Rounding is fine for a display
percentage — and only there; quantities themselves are never rounded (`setScale(3, UNNECESSARY)`).

### 422 vs 409
- **422** — the input is wrong on its own: threshold ≥ capacity, a fuel category that doesn't exist.
- **409** — the input is fine but conflicts with current state: capacity below the litres in the
  tank right now (`CAPACITY_BELOW_STOCK`), switching fuel or deleting while fuel remains (`TANK_NOT_EMPTY`).
The client fixes a 422 by changing the request; a 409 by changing the world first.

### Ordering two dependent updates
Capacity and threshold must satisfy `threshold < capacity` at every step. Growing: capacity first,
then threshold. Shrinking: threshold first, then capacity. Doing it in a fixed order would reject
valid requests that change both.

### Avoiding N+1 with a small lookup table
Listing tanks shows each tank's fuel name. Instead of one category query per tank, the service
loads the (tiny) category table once into a `Map<Long, FuelCategory>` per request.

### References in request bodies
A `fuelCategoryId` that doesn't resolve is a field error (422 on `fuelCategoryId`), not a 404:
the resource being created exists conceptually; one of its inputs is invalid.

---

## Phase 10B — Tank calibration

### `TreeMap` as a lookup table with neighbours
A calibration chart maps dip (mm) to volume (L). Converting a reading between two rows needs the
nearest rows below and above: `NavigableMap.floorEntry(k)` and `ceilingEntry(k)`, both O(log n).
A `HashMap` can't answer "the next key below"; a sorted array with binary search could, but the
map keeps the code obvious.

**Interview questions**
1. `floorKey` vs `lowerKey`? *(≤ vs strictly <.)*
2. Why is `TreeMap` O(log n)? *(Red-black tree: balanced binary search tree.)*
3. When would you prefer a sorted array? *(Read-only, very large, cache-friendly; `Arrays.binarySearch`.)*

### `BigDecimal` keys: `TreeMap` vs `HashMap`
`HashMap` uses `equals`/`hashCode`; `BigDecimal.equals` includes the scale, so `100` and `100.0`
are two different keys. `TreeMap` uses `compareTo`, which ignores scale, so they are one key —
the right semantics for "the same dip". (The general rule: a sorted collection's comparator
should be *consistent with equals*; `BigDecimal` is the famous exception, documented in its Javadoc.)

### Linear interpolation, exactly
`v = v0 + (d − d0)·(v1 − v0) / (d1 − d0)`: subtraction and multiplication are exact with
`BigDecimal`; only the final division needs a scale (millilitres) and a rounding mode. Rounding
there is honest — the chart itself approximates the tank's geometry — and dips outside the chart
are refused rather than extrapolated.

### An always-valid value object
`CalibrationChart` validates in its constructor (2–2000 points, no duplicate dips, volumes strictly
increasing) and is immutable (`Collections.unmodifiableNavigableMap`). Code holding a chart never
re-checks it; an invalid chart cannot exist.

### Replace-the-whole-set under concurrency
"Delete all rows, insert the new ones" looks atomic inside a transaction but isn't under
concurrency: in READ COMMITTED, a second transaction's `DELETE` waits for the first, then deletes
only the rows it saw when its statement started — not the first transaction's new rows. Result:
duplicate-key errors or a chart mixing two versions. Locking the parent row (`SELECT ... FOR
UPDATE` on the tank) first serializes replaces; the PostgreSQL test races eight of them and
requires one intact chart.

### Validation paths into lists
`Validator.each` reports errors per element (`points[1].dipMm`), so a client can highlight the exact
row in a 2000-row chart instead of guessing.

## Phase 10C — Stock movements

### Lost updates and `SELECT ... FOR UPDATE`
An adjustment is a read-modify-write: read the stock, check it, write stock ± quantity. Two
transactions doing that at once under READ COMMITTED both read 5000, both write their own result,
and one change vanishes — a *lost update*. `findByIdForUpdate` takes a row lock at the read, so
the second transaction waits until the first commits and then reads the new stock. The rule is
checked against the locked row, which is why the 409 message can quote the real numbers. The
PostgreSQL test races 200 adjustments from 8 threads (a `CountDownLatch` releases them together)
and requires the exact final stock and an unbroken ledger chain (each `balance_after` = previous
+ quantity, in id order); a second test races eight 30 L losses against 100 L and requires
exactly three to win.

**Interview questions**
1. Name two alternatives to a row lock. *(Optimistic locking with a version column and retry;
   an atomic `UPDATE ... SET stock = stock - ? WHERE stock >= ?` checking the row count.)*
2. Why not `SERIALIZABLE` everywhere? *(Correct but aborts conflicting transactions; every caller
   must retry. A targeted lock is cheaper and simpler here.)*
3. Why does the ledger write belong in the same transaction? *(Atomicity: a failing ledger insert
   must undo the stock change — tested by injecting a failing ledger.)*

### `PriorityQueue` for top-k
"The k most urgent of n tanks" doesn't need a full sort. A `PriorityQueue` ordered *least* urgent
first, capped at k elements, drops its head whenever it grows to k + 1 — what remains are the k
most urgent. O(n log k) time, O(k) memory; draining the heap yields least urgent first, so the
result is reversed. A randomized test (200 rounds, fixed seed) checks it against `sorted().limit(k)`.

**Interview questions**
1. Is `PriorityQueue`'s iterator ordered? *(No — only `poll()`/`peek()` respect the order.)*
2. Min-heap or max-heap for "k smallest"? *(A max-heap of size k: the largest of the kept ones
   is the one to evict.)*
3. Complexity of `offer`/`poll`/`peek`? *(O(log n), O(log n), O(1).)*

### Comparing ratios exactly
Urgency is stock ÷ threshold. Dividing `BigDecimal`s needs a scale and rounding, and two close
ratios could round to the same value. Cross-multiplying compares them exactly:
`a.stock × b.threshold` vs `b.stock × a.threshold` (thresholds are positive, so the direction of
the inequality is preserved). `Comparator.thenComparing` adds the tie-breakers (litres, then tank
number) so the order is total and stable.

### Enums with behaviour
`StockMovementType` constants override `allowsSignOf` (constant-specific class bodies): OPENING
≥ 0, GAIN > 0, LOSS < 0 — the same rule as the database's `fuel_stock_transactions_sign_check`.
`StockAdjustmentDirection` maps a request's direction to a movement type and a signed quantity,
so the "sign" decision lives in one place.

### Calendar days vs instants
Timestamps are stored as instants (UTC). "Movements on 30 November" depends on *where*: in India
that day is `[2026-11-29T18:30Z, 2026-11-30T18:30Z)`. The `Clock` carries the business zone
(`app.time-zone`); `LocalDate.atStartOfDay(zone)` gives each bound, and `to` is made exclusive with
`to.plusDays(1)` — half-open ranges never double-count the boundary and also handle days that are
23 or 25 hours long under DST.

### Precision at the boundary
`Instant` has nanoseconds; PostgreSQL `TIMESTAMPTZ` keeps microseconds and *rounds* the rest, so
`23:59:59.9999996` would be stored as the next day. Adjustments truncate to microseconds first
(`truncatedTo(ChronoUnit.MICROS)`), keeping the response identical to the stored row.

## Phase 11A — Dispensers

### Enums with behaviour (fields in the constructor)
`DispenserStatus` carries two booleans per constant — `canDispense` and `acceptsNewNozzles` — set
through the enum's constructor. Callers ask `status.canDispense()` instead of writing
`status == ACTIVE` in five places; adding a state (say `TESTING`) means one new line that must
answer both questions, and the compiler won't let you forget a constructor argument. (Phase 10C's
`StockMovementType` showed the other style: constant-specific method bodies, for behaviour that is
more than a flag.)

**Interview questions**
1. Can an enum have a constructor? Is it public? *(Yes; always private, implicitly.)*
2. Fields vs `switch` over the enum vs constant-specific bodies? *(Fields for data; bodies for
   behaviour that differs; a `switch` keeps logic outside the enum — fine with Java 21's
   exhaustive `switch` expressions, which fail to compile when a constant is missing.)*
3. Why `EnumSet` for a set of statuses? *(A bit vector: compact, fast, ordered by declaration.)*

### `LocalDate` end to end
`installedOn` is a calendar date with no time zone: `LocalDate` in Java, `DATE` in PostgreSQL
(`setObject`/`getObject(…, LocalDate.class)` — JDBC 4.2), an ISO string in JSON (`"2024-05-01"`,
Jackson's `JavaTimeModule` with `WRITE_DATES_AS_TIMESTAMPS` off). Using an `Instant` here would
invent a time and a zone that don't exist. "Not in the future" does need a zone — *whose* today?
— so the validator takes the application `Clock` (business zone): just after midnight in India
the 3rd is valid although UTC is still on the 2nd.

### Check-then-act and the unique index
"Is the code free? Then insert" is a race: two transactions can both see "free". The pre-check
gives a friendly 409 in the common case; the partial unique index is the real guard, and its
violation (SQLState 23505, translated to `DataIntegrityViolationException` with the constraint
name) is mapped to the *same* 409. The PostgreSQL test fires eight concurrent creates of one code
and requires exactly one winner. Partial indexes (`WHERE deleted_at IS NULL AND serial_number IS
NOT NULL`) make soft-deleted rows and missing serial numbers not count.

### Test fakes that behave like the database
The in-memory repository enforces the two "indexes" with private checks, so a test can override
the public `existsByCode` to simulate the race and still hit the index — a fake whose guard can be
switched off by the code under test would prove nothing. It also orders `NULL` dates like
PostgreSQL (last ascending, first descending) with `Comparator.nullsLast`, reversed for DESC.

## Phase 11B — Nozzles

### Associations without an ORM
A nozzle belongs to a dispenser and draws from a tank. In the database those are foreign keys
(`dispenser_id`, `tank_id`); in Java the entity holds the *ids*, not object references — no lazy
loading, no hidden queries, and an entity is never half-loaded. The service resolves the related
rows it needs explicitly. For a page of nozzles it builds a small per-request cache
(`Map.computeIfAbsent`) so each dispenser and tank is read once, avoiding the classic N+1 query
problem an ORM's lazy associations can cause. The nozzle's fuel isn't stored at all: it is the
tank's fuel, so it can never disagree with it.

### Lock ordering prevents deadlocks
A deadlock needs a cycle: transaction A holds X and waits for Y while B holds Y and waits for X.
If every transaction takes its locks in one global order — here dispenser, then tank, then nozzle
— a cycle can't form, because nobody ever waits for a lock "earlier" than one they hold. The
update path needs the nozzle's dispenser id *before* locking, so it reads the nozzle unlocked
first (the dispenser id never changes) and locks the nozzle last. PostgreSQL would detect a
deadlock and abort one transaction (SQLState `40P01`), but that is an error to the user; the order
avoids it. The PostgreSQL test runs 8 threads re-plumbing nozzles across two tanks and dispensers.

**Interview questions**
1. Name the four Coffman conditions for deadlock. *(Mutual exclusion, hold and wait, no
   preemption, circular wait — lock ordering removes circular wait.)*
2. `synchronized` on two objects in different orders in two threads — what happens? *(The same
   deadlock, in the JVM; `jstack` shows it. Order the locks, or use `tryLock` with a timeout.)*
3. Why lock the tank when fitting a nozzle? *(Check-then-act: "the tank is live, fit the nozzle"
   must not interleave with "the tank feeds no nozzle, delete it". Both lock the tank row, so one
   waits and then re-checks the committed state.)*

### `FOR UPDATE` under READ COMMITTED re-checks the row
When the fit waits on the tank lock and the delete commits first, PostgreSQL re-evaluates the
waiting `SELECT ... WHERE deleted_at IS NULL FOR UPDATE` against the new row version: it now
returns nothing, and the fit fails with "tank does not exist" instead of fitting a nozzle to a
deleted tank. The test races the two 20 times and requires exactly one winner each time.

### Behaviour on the enum, again
`NozzleStatus.allowsTankChange()` and `TankStatus.canFeedNewNozzles()` keep the rules next to the
states; `canDispense` for a nozzle is the conjunction of three enums' answers (nozzle, dispenser,
tank), computed in one place (`NozzleMapper.canDispense`).

### A latent bug the tenth migration exposed
The migration test sorted file names as strings, and `"V10__"` sorts before `"V1__"` because `'0'`
(0x30) comes before `'_'` (0x5F). Flyway orders by *version number*; so must anything that reads
migrations in order. `Comparator.comparingInt(version)` fixes it — the general lesson: never sort
numbers as text.

## Phase 11C — Meter readings

### `BigDecimal` arithmetic that stays exact
Dispensed litres are `closing.subtract(opening)` and the opening gap `opening.subtract(previous)`.
Both operands carry scale 3, so `subtract` returns scale 3 with no rounding — `subtract`, `add`
and `multiply` never round; only `divide` (and `setScale` with a rounding mode) can. Readings
enter through `setScale(3, RoundingMode.UNNECESSARY)`, which throws instead of quietly rounding
`1000.0005`. Comparisons use `compareTo` (`1000.0` and `1000.000` are `compareTo`-equal but not
`equals`-equal), and "is there a gap?" is `signum() != 0`.

**Interview questions**
1. `new BigDecimal("1.10").equals(new BigDecimal("1.1"))`? *(false — scale differs; `compareTo` is 0.)*
2. Why `new BigDecimal("0.1")` and not `new BigDecimal(0.1)`? *(The double 0.1 is
   0.1000000000000000055…; the string is exact. `BigDecimal.valueOf(0.1)` goes through
   `Double.toString`, which is also "0.1".)*

### `LocalDate`, `LocalTime`, `ZonedDateTime` together
A shift is two `LocalTime`s (06:00–14:00); a reading belongs to a *business day* (`LocalDate`);
"now" is a `ZonedDateTime` in the business zone. `Shift.startsAt(day, zone)` combines them
(`ZonedDateTime.of(date, time, zone)`), and a night shift (22:00–06:00) ends at
`day.plusDays(1)`. At 01:30 on the 5th the running night shift is the *4th's*:
`businessDateAt(now)` steps back a day when the shift crosses midnight and `now` is before its
end. A start time that falls into a daylight-saving gap is moved forward by `ZonedDateTime.of`,
so it always exists (tested with Europe/London). `minusMinutes(grace)` gives the earliest moment a
shift may be recorded, so a future shift is refused with `isBefore`.

### Generated columns
`dispensed_litres` and `opening_gap_litres` are `GENERATED ALWAYS AS (...) STORED`: PostgreSQL
computes them on every write, so reports and the partial index of gaps can't disagree with the
readings. The INSERT and UPDATE statements never name them (writing one is an error); Java
computes the same values for responses, and the PostgreSQL test checks they agree.

### Partial unique indexes as business rules
"At most one open reading per nozzle" is `UNIQUE (nozzle_id) WHERE closing_reading IS NULL`. The
service checks under the nozzle's row lock (so concurrent opens queue and the second sees the
first), and the index guarantees it for any writer — eight concurrent opens yield exactly one.

## Phase 11D — Nozzle maintenance

### State machines inside enums and SQL check constraints
`MaintenanceStatus` models a one-way lifecycle (`IN_PROGRESS` → `COMPLETED` or `CANCELLED`). Each
constant knows `isOpen()` / `isTerminal()`, and `canTransitionTo(next)` uses an expression `switch`
to allow leaving `IN_PROGRESS` only once. The database enforces the matching invariant in
`nozzle_maintenance_logs_state_check`: `IN_PROGRESS` forbids completion/cancellation columns and
cost, `COMPLETED` requires `completed_at`, `completed_by` and `cost`, and `CANCELLED` requires
`cancelled_at` and `cancelled_by` with `cost IS NULL`. Entity methods (`complete`, `cancel`) fail
with `IllegalStateException` on illegal transitions, and the service maps them to `409 Conflict`
(`MAINTENANCE_NOT_OPEN`).

**Interview questions**
1. Why put transition rules on the enum/entity instead of only in the service? *(Domain invariants hold regardless of which caller or test constructs or mutates the entity.)*
2. Why separate `completed_at` and `cancelled_at` instead of overloading one timestamp? *(Querying completed work duration and reporting costs never confuses cancelled logs with finished repairs.)*

### `Duration` arithmetic and ISO-8601 vs numeric projection
Elapsed maintenance time is `Duration.between(startedAt, completedAt)` when `COMPLETED` (`null`
otherwise), and per-nozzle summaries combine durations with `Duration::plus` from `Duration.ZERO`.
Because `JsonCodec` enables `JavaTimeModule` and disables `WRITE_DATES_AS_TIMESTAMPS`, Jackson
serializes `Duration` as ISO-8601 (`"PT1H15M"`). Exposing both `duration` (`Duration`) and
`durationMinutes` (`Long`) keeps API responses exact for time math and convenient for UI tables.
Rounding to whole minutes happens only in the final projection, never before summing (`30s + 30s`
is `1 minute`, not `0 + 0`).

### PostgreSQL `FILTER (WHERE ...)` aggregates and shared nozzle locks
`JdbcNozzleMaintenanceRepository` summarizes counts, total duration and total cost in one table
scan using `count(*) FILTER (WHERE status = ...)`, `SUM(completed_at - started_at) FILTER (...)`
and `SUM(cost) FILTER (...)`. `EXTRACT(EPOCH FROM ...)` converts the summed SQL `INTERVAL` to
exact milliseconds (`Duration.ofMillis`), keeping Java and SQL summaries identical even when no
completed rows match (`COALESCE(..., INTERVAL '0')`).

Across Phases 11B–11D, every service locking a nozzle acquires `fuel_nozzles ... FOR UPDATE`
*before* any reading or maintenance row (`Nozzle → MeterReading / NozzleMaintenanceLog`), so
starting maintenance, opening a shift reading, changing nozzle status and deleting a nozzle
serialize cleanly without deadlocks.

## Phase 12A — Suppliers & purchase orders

### One-to-many persistence without N+1 queries
A `PurchaseOrder` owns an immutable `List<PurchaseOrderItem>` whose lines share one transaction:
1. **Batch writes (`jdbc.batchUpdate`):** creating or replacing a draft inserts the parent header via
   `insertAndReturnId` and sends all `purchase_order_items` rows in a single JDBC batch round trip
   instead of one `INSERT` per item.
2. **Batch reads (`IN (...)`):** `JdbcPurchaseOrderRepository.search` fetches one page of header
   rows first, then loads all child items for those order IDs in one `WHERE purchase_order_id IN (?, ...)`
   query and groups them into a `Map<Long, List<PurchaseOrderItem>>`. Similarly,
   `SupplierRepository.findByIdsIncludingDeleted` resolves supplier names for the whole page in one
   query (even for suppliers soft-deleted after older orders closed).

### `BigDecimal` line-item arithmetic and header totals
Each `PurchaseOrderItem` validates input precision with `RoundingMode.UNNECESSARY` (quantities to 3
decimals, prices and tax rates to 2 decimals) and computes `taxableAmount = qty * price` and
`taxAmount = taxableAmount * taxRate / 100` using `RoundingMode.HALF_UP` at scale 2. Setting
`lineTotal = taxableAmount.add(taxAmount)` and summing line totals onto the header guarantees that
`line_total = taxable_amount + tax_amount` and `total_amount = taxable_amount + tax_amount` hold
identically in Java and PostgreSQL `CHECK` constraints.

### Lock order across parent/child aggregates and nested validation
`DefaultPurchaseOrderService` acquires row locks in a strict order — `Supplier` first, then
`PurchaseOrder` — so registering a PO and soft-deleting a supplier serialize cleanly on the supplier
row without deadlocks. `PurchaseOrderValidators` reuses `Validator.each("items", ..., ITEM)` to
collect per-element errors such as `items[0].quantityLitres` alongside top-level cross-field
`objectRule` checks (`expectedDeliveryDate >= orderDate`, mandatory cancellation `reason`).

## Phase 12B — Fuel purchases

### Multi-table ACID transactions and polymorphic ledger references
Receiving a tanker delivery in `DefaultFuelPurchaseService.receive` coordinates four tables inside
a single `TransactionOperations.inTransaction` boundary:
1. Insert the invoice row in `fuel_purchases` (enforcing `(supplier_id, invoice_number)` uniqueness
   and payment/tax invariants) and obtain the generated primary key.
2. Add the delivered quantity to `fuel_tanks.current_stock_litres` via `FuelTank.applyMovement`.
3. Append an immutable `PURCHASE` movement in `fuel_stock_transactions` carrying
   `reference_type = 'FUEL_PURCHASE'` and `reference_id = saved.id()`, checked in SQL by
   `fuel_stock_transactions_reference_check` (paired null/non-null columns).
4. Recompute cumulative received litres per fuel category (`sumReceivedByFuelForOrder`) and update
   any linked `purchase_orders` row to `PARTIALLY_RECEIVED` or `RECEIVED`.

If any step fails (such as a constraint violation or ledger failure), Spring-free `TransactionManager`
rolls back the JDBC connection so stock balances, invoices, and PO status never drift out of sync.

### Cross-module pessimistic lock ordering (`Supplier -> PurchaseOrder -> FuelTank -> FuelPurchase`)
Multiple concurrent endpoints contend on the same rows (receiving deliveries, adjusting tank stock,
updating POs, and soft-deleting suppliers). Every service follows one strict global lock acquisition
hierarchy using `SELECT ... FOR UPDATE`:
- `Supplier` before `PurchaseOrder` before `FuelTank` before child rows (`FuelPurchase`).
- Concurrent tanker receipts into the same tank serialize at `tanks.findByIdForUpdate`, ensuring
  `CAPACITY_EXCEEDED` and `PO_QUANTITY_EXCEEDED` checks read committed post-lock state without lost
  updates or AB-BA deadlocks.

### Domain payment state machine and `BigDecimal` invoice invariants
`FuelPurchase` isolates monetary rounding (`taxable = qty * price`, `tax = taxable * taxRate / 100`
with `RoundingMode.HALF_UP` at scale 2) and mirrors `PaymentStatus.canTransitionTo` transitions
(`UNPAID -> PARTIALLY_PAID | PAID`, `PARTIALLY_PAID -> PARTIALLY_PAID | PAID`, `PAID` terminal).
Every domain state guard (`applyPayment`, `updatePayment`) is paired with PostgreSQL `CHECK`
constraints (`fuel_purchases_amount_sum_check`, `fuel_purchases_payment_consistency_check`), while
timestamps (`receivedAt`, `paidAt`) truncate to microseconds (`ChronoUnit.MICROS`) to match
PostgreSQL `TIMESTAMPTZ` precision.

## Phase 13A–13C — Sales, payments & concurrency

### Ascending multi-tank row locking and meter-reading reconciliation (Phase 13A)
A multi-nozzle POS sale can draw from several nozzles across multiple underground tanks in one
request:
1. Resolve each requested nozzle's `tankId`, deduplicate into sorted `TreeSet<Long>` collections, and
   lock **`FuelTank` rows in ascending ID order first**, then **`FuelNozzle` rows in ascending ID
   order**. Keeping tank locks strictly before nozzle locks matches `NozzleService`, while
   ascending tank/nozzle order eliminates AB-BA cycle deadlocks when concurrent sales list
   nozzles in opposite orders.
2. Re-verify `lockedNozzle.tankId()` matches the locked tank (retrying via
   `TransientDataAccessException` if a nozzle was moved concurrently before the lock landed),
   snapshot `category.pricePerLitre()` at transaction time, deduct stock, and append signed
   `StockMovementType.SALE` ledger entries (`referenceType = "SALE"`).
3. `MeterReadingService.discrepancies` joins closed `(nozzle_id, reading_date, shift_id)` shift
   totals with completed POS sales (`recordedSalesLitres` and `dispensed - recordedSales`),
   catching unbilled fuel flow alongside opening gaps.

### Polymorphic payment strategies, `EnumMap` and `StringBuilder` receipts (Phase 13B)
Each tender (`CASH`, `UPI`, `CARD`) implements `PaymentStrategy` (`CashPaymentStrategy`,
`UpiPaymentStrategy`, `CardPaymentStrategy`) registered in a complete `EnumMap<PaymentMethod,
PaymentStrategy>` (`PaymentStrategies`). `EnumMap` validates completeness against `PaymentMethod`
enum constants and provides O(1) array-backed lookup for per-method reference validation (`UPI`/`CARD`
mandatory UTR/RRN) and receipt formatting. Split payments are summed at scale 2 (`422
PAYMENT_MISMATCH` on any discrepancy), and `SaleReceiptFormatter` uses a single `StringBuilder` to
assemble 44-column thermal POS receipts cleanly.

### Idempotency keys, transient retries and `CompletableFuture` stock contention (Phase 13C)
`DefaultSaleService` guards duplicate HTTP retries using an optional `Idempotency-Key` header paired
with a canonical SHA-256 `requestHash` (`MessageDigest` + `HexFormat`):
- Matching `(idempotency_key, request_hash)` replays the original `SaleResponse` with `200 OK`
  without re-dispensing fuel; mismatched payloads trigger `409 IDEMPOTENCY_KEY_REUSE`.
- Catching `DataIntegrityViolationException` on `sales_idempotency_key` **outside**
  `TransactionOperations.inTransaction` ensures PostgreSQL rolls back the conflicted transaction
  before a fresh `SELECT` reads the concurrent winner.
- Transactional execution wraps `TransientDataAccessException` (deadlock `40P01`, serialization
  failure `40001`) in bounded retries (`DEFAULT_MAX_RETRIES = 3`).
- `POST /sales/{id}/cancel` acquires `FuelTank` locks in ascending ID order before the `Sale` lock,
  enforces `SaleStatus.COMPLETED -> CANCELLED`, restores stock, and records `SALE_REVERSAL` ledger
  rows. `SalePostgresTest` validates stock integrity using 12 `CompletableFuture` threads racing behind
  one `CountDownLatch` (`5` winners, `7` `INSUFFICIENT_STOCK`, `0.000` L remaining).
