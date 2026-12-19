package org.kobol_lang.resilience;

/**
 * Vendor-neutral resilience entry point.
 *
 * <p>Retry and timeout guard one call. Circuit breakers and bulkheads are named,
 * stateful resources that must be created once and reused. The no-op
 * implementation validates input, then calls through without retry, deadline,
 * breaker, or concurrency limit; use it only as an explicit fail-open default.
 */
public interface Resilience {
    /** Runs the action with the retry policy. */
    <T> T retry(String name, RetryPolicy policy, ResilientCall<T> action) throws Exception;

    /** Runs the action within the deadline. */
    <T> T timeout(String name, TimeoutPolicy policy, ResilientCall<T> action) throws Exception;

    /** Returns a named circuit breaker. Reuse the returned instance. */
    CircuitBreaker circuitBreaker(String name, CircuitBreakerPolicy policy);

    /** Returns a named bulkhead. Reuse the returned instance. */
    Bulkhead bulkhead(String name, BulkheadPolicy policy);

    /** Fail-open implementation that validates input and adds no protection. */
    static Resilience noop() {
        return NoopResilience.INSTANCE;
    }
}
