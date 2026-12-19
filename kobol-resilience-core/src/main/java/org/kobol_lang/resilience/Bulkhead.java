package org.kobol_lang.resilience;

/**
 * Named, stateful concurrency limiter.
 *
 * <p>A call with no free permit throws {@link ResilienceException} with code
 * {@link ResilienceCodes#BULKHEAD_FULL} after the policy wait elapses.
 */
public interface Bulkhead {
    /** Stable name used by diagnostics and metrics. */
    String name();

    /** Runs the call while holding one permit. */
    <T> T execute(ResilientCall<T> action) throws Exception;

    /** Permits that can be taken without waiting. */
    int availableConcurrentCalls();
}
