package org.kobol_lang.resilience;

/** Observable state of a circuit breaker. */
public enum CircuitState {
    /** Calls pass through. */
    CLOSED,
    /** Calls are rejected until the open-state wait elapses. */
    OPEN,
    /** A bounded number of probe calls check whether the dependency recovered. */
    HALF_OPEN
}
