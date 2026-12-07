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
| Collections (`HashMap`, `TreeMap`, `Deque`, `PriorityQueue`, `ConcurrentHashMap`) | 3A, 7C, 10A, 10B |
| Lambdas, functional interfaces, streams, collectors | 3A, 4B, 14, 18, 20A |
| Generics, wildcards, bounded types | 3A, 4A, 6B |
| Exceptions, try-with-resources, I/O, NIO | 1A, 2, 3B, 20B |
| Reflection and annotations | 8 |
| Records, enums, immutability | 1A, 4A, 11A, 17 |
| Multithreading, executors, `CompletableFuture`, locks, atomics | 1A, 2, 13C, 16B, 19 |
| Date and Time API | 11B, 15A, 15B, 16A |
| JDBC, transactions, isolation, batching, pooling | 6A, 6B, 12B, 13A |
