package org.kobol_lang.resilience;

/** Stable diagnostic codes emitted by resilience contracts and adapters. */
public final class ResilienceCodes {
    /** A caller supplied an invalid name, policy, or action. */
    public static final String INVALID_ARGUMENT = "INVALID_ARGUMENT";
    /** Every retry attempt failed. */
    public static final String RETRY_EXHAUSTED = "RETRY_EXHAUSTED";
    /** The action exceeded its timeout. */
    public static final String TIMEOUT_EXCEEDED = "TIMEOUT_EXCEEDED";
    /** The circuit breaker is open and rejected the call. */
    public static final String CIRCUIT_OPEN = "CIRCUIT_OPEN";
    /** The bulkhead has no free permit within the wait budget. */
    public static final String BULKHEAD_FULL = "BULKHEAD_FULL";

    private ResilienceCodes() {
    }
}
