package org.kobol_lang.resilience;

/** Named category for a resilience failure. */
public enum ResilienceErrorCategory {
    /** A caller supplied an invalid value or configuration. */
    CONFIGURATION,
    /** The call failed and a later attempt may succeed. */
    TRANSIENT,
    /** The circuit breaker rejected the call. */
    OPEN_CIRCUIT,
    /** The bulkhead has no free permit. */
    CAPACITY,
    /** The call exceeded its deadline. */
    TIMEOUT
}
