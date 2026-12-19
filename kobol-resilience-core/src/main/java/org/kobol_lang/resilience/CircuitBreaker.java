package org.kobol_lang.resilience;

/**
 * Named, stateful circuit breaker.
 *
 * <p>A rejecting breaker throws {@link ResilienceException} with code
 * {@link ResilienceCodes#CIRCUIT_OPEN}. A permitted call that fails may still
 * throw the original failure.
 */
public interface CircuitBreaker {
    /** Stable name used by diagnostics and metrics. */
    String name();

    /** Runs the call when the breaker permits it. */
    <T> T execute(ResilientCall<T> action) throws Exception;

    /** Current state at the time of the call. */
    CircuitState state();

    /** Immutable counter snapshot. */
    CircuitBreakerMetrics metrics();

    /** Returns the breaker to the closed state and clears its window. */
    void reset();
}
