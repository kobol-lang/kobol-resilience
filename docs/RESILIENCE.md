# Resilience Contracts and Resilience4j Adapter

Vendor-neutral resilience ports for Kobol services, plus a Resilience4j 2.4
implementation. No Spring, no CDI, and no container.

This repository owns the resilience slice of the P2 operations capability. It
publishes a Java 8 contract module and a Java 17 adapter. Callers get retry,
timeout, circuit breaker, and bulkhead behavior through four narrow ports; only
the adapter imports Resilience4j.

## Strategy

One place decides what a policy means. The contracts define validation, policy
defaults, names, and failure codes. The adapter maps the same policy to a
Resilience4j configuration and translates the framework's rejection signals
back to stable Kobol codes.

| Module | JVM floor | Job |
| --- | ---: | --- |
| `kobol-resilience-core` | Java 8 | Policy, name, state, metrics, and diagnostic contracts |
| `kobol-resilience4j` | Java 17 | Resilience4j 2.4 implementation |

`kobol-resilience-core` has no external runtime dependency and references no
Resilience4j type. Resilience4j types stay inside `kobol-resilience4j`.

## Module rules

1. `kobol-resilience-core` stays Java 8 bytecode and must have an empty external
   runtime dependency set.
2. `kobol-resilience-core` must not reference `io.github.resilience4j` bytecode.
3. `kobol-resilience4j` ships Java 17 bytecode and resolves Resilience4j `2.4.0`.
4. A resource name is non-blank, at most 128 characters, and contains only
   letters, digits, `.`, `_`, `-`, and `:`. Both modules apply the same rule.
5. An `Error` is never retried.
6. A retry policy never sees an `Error`; the predicate only classifies normal
   failures.
7. A circuit breaker and a bulkhead are named, stateful resources. Create them
   once and reuse the returned instance.
8. The adapter caches a circuit breaker or bulkhead by name. The first policy
   registered for a name wins.
9. The caller owns the executor used for timeouts. The adapter does not create
   or shut down a thread pool.

## Policy defaults

| Policy | Defaults |
| --- | --- |
| Retry | 3 attempts, 200 ms initial delay, multiplier 2.0, 2 s cap, no jitter |
| Timeout | 1 s |
| Circuit breaker | 100-call window, 10 minimum calls, 50% failure rate, 100% slow-call rate, 60 s slow-call threshold, 60 s open state, 10 half-open probes |
| Bulkhead | 25 concurrent calls, no wait |

A zero initial retry delay means "retry immediately". The adapter honours it; it
does not raise the delay to the framework's 1 ms minimum.

## Failure codes

| Code | Category | Raised when |
| --- | --- | --- |
| `RETRY_EXHAUSTED` | `TRANSIENT` | Every attempt under a matching retry policy failed |
| `TIMEOUT_EXCEEDED` | `TIMEOUT` | The action did not finish within its deadline |
| `CIRCUIT_OPEN` | `OPEN_CIRCUIT` | The breaker rejected the call |
| `BULKHEAD_FULL` | `CAPACITY` | No permit became free within the wait budget |
| `INVALID_ARGUMENT` | `CONFIGURATION` | Reserved for adapters that surface argument failures as diagnostics |

A failure that the retry predicate does not match propagates unchanged. A
failure recorded by the circuit breaker also propagates unchanged; only the
breaker's own rejection is translated.

`ResilienceException` carries the code, category, message, remediation hint, and
cause. The message names the resource and the attempt budget or deadline; it
does not include the downstream error message.

## Usage

```java
Resilience resilience = new Resilience4jResilience(timeoutExecutor);

String result = resilience.retry(
    "orders.lookup",
    RetryPolicy.builder().maxAttempts(3).initialDelayMillis(50L).build(),
    () -> orderClient.lookup(orderId)
);

CircuitBreaker breaker = resilience.circuitBreaker(
    "orders.lookup",
    CircuitBreakerPolicy.builder().failureRateThreshold(40.0).build()
);

String guarded = breaker.execute(() -> orderClient.lookup(orderId));
```

The no-op implementation is an explicit fail-open default:

```java
Resilience resilience = Resilience.noop();
```

It validates input, runs the action once, and adds no retry, deadline, breaker,
or concurrency limit. A no-op circuit breaker always reports `CLOSED` and empty
metrics.

## Compatibility rule

Use the latest artifact that still supports the target JVM.

| Artifact | Version | Why |
| --- | ---: | --- |
| Resilience4j BOM | `2.4.0` | Current stable line; adapter stays on Java 17 |
| JUnit | `5.14.5` | Last JUnit line that runs on the Java 8 gate |
| JUnit | `6.1.3` | Current line for the Java 17 adapter |
| Gradle | `9.5.1` | Build tooling on JDK 21 |

Pins live in `gradle/libs.versions.toml`. Core compiles with
`options.release.set(8)`; the adapter compiles with `options.release.set(17)`.

## Build

```powershell
.\gradlew.bat :kobol-resilience-core:check :kobol-resilience4j:check --console=plain
```

`check` runs the module tests, the cross-JVM test tasks, and four gates:

1. class major version at or below 52 for core and 61 for the adapter;
2. jar entries free of Spring, Kotlin, `ru.nsk`, and `module-info.class`;
3. core has an empty external runtime graph;
4. the adapter resolves exactly Resilience4j `2.4.0`, the four expected modules,
   one `kobol-resilience-core`, and no cross-capability dependency.

Publish both modules to the local Maven cache:

```powershell
.\gradlew.bat :kobol-resilience-core:publishToMavenLocal :kobol-resilience4j:publishToMavenLocal
```

## Verification

- Core tests: 15 pass on Java 8, 17, and 21.
- Adapter tests: 11 pass on Java 17 and 21.
- Core jar: 25 classes, major 52.
- Adapter jar: 5 classes, major 61.
- Core POM: no dependencies.
- Adapter POM: imports `resilience4j-bom 2.4.0`; `kobol-resilience-core`
  `0.1.6-SNAPSHOT` at compile scope; retry, circuit breaker, bulkhead, and
  time limiter at runtime scope.

## Not done

- Rate limiting and concurrency isolation beyond the semaphore bulkhead.
- A composite decorator that applies retry, timeout, breaker, and bulkhead in a
  fixed order.
- Dynamic policy changes after a named breaker or bulkhead is created.
- Retry metrics across calls; the adapter creates a retry per call because the
  contract has no retry registry.
- Thread-local or context propagation across guarded calls.
- API security (`kobol-api-security`) and OpenAPI (`kobol-api-openapi`).

## Risks

- Timeout needs an executor, and the adapter cannot pick a safe pool size for
  the caller. A fixed, bounded pool with a rejection policy is the expected
  production setup.
- A cached breaker or bulkhead keeps its first policy. Register all resources at
  startup and do not reuse a name with a different policy.
- Resilience4j records breaker failures using its own predicate. An `Error` may
  still be recorded even though retry never repeats it.
- The adapter translates a rejection only. A caller that needs a uniform failure
  type must wrap downstream failures explicitly.
- The timeout wrapper distinguishes a deadline from an action failure by wrapping
  action exceptions. A custom executor that loses the wrapper is unsupported.
- A task that ignores interruption keeps its worker busy after a timeout, even
  though the caller already received a `TIMEOUT_EXCEEDED` failure. Bound the
  timeout pool and make blocking work interruptible.
- A no-op adapter hides missing protection. Use it only as an explicit default in
  tests or local wiring.
