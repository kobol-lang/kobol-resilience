package org.kobol_lang.resilience;

/** Immutable snapshot of circuit breaker counters. */
public final class CircuitBreakerMetrics {
    private static final CircuitBreakerMetrics EMPTY =
        new CircuitBreakerMetrics(0L, 0L, 0L, 0L, 0.0, 0.0);

    private final long successfulCalls;
    private final long failedCalls;
    private final long slowCalls;
    private final long notPermittedCalls;
    private final double failureRate;
    private final double slowCallRate;

    private CircuitBreakerMetrics(
        long successfulCalls,
        long failedCalls,
        long slowCalls,
        long notPermittedCalls,
        double failureRate,
        double slowCallRate
    ) {
        this.successfulCalls = successfulCalls;
        this.failedCalls = failedCalls;
        this.slowCalls = slowCalls;
        this.notPermittedCalls = notPermittedCalls;
        this.failureRate = failureRate;
        this.slowCallRate = slowCallRate;
    }

    /** A snapshot with no traffic. */
    public static CircuitBreakerMetrics empty() {
        return EMPTY;
    }

    /**
     * Creates a validated snapshot.
     *
     * <p>An adapter that has no rate yet must report {@code 0.0}, not a negative
     * sentinel.
     */
    public static CircuitBreakerMetrics of(
        long successfulCalls,
        long failedCalls,
        long slowCalls,
        long notPermittedCalls,
        double failureRate,
        double slowCallRate
    ) {
        Guards.atLeast(successfulCalls, 0L, "Successful calls");
        Guards.atLeast(failedCalls, 0L, "Failed calls");
        Guards.atLeast(slowCalls, 0L, "Slow calls");
        Guards.atLeast(notPermittedCalls, 0L, "Not-permitted calls");
        Guards.finite(failureRate, "Failure rate");
        Guards.finite(slowCallRate, "Slow call rate");
        if (failureRate < 0.0 || failureRate > 100.0) {
            throw new IllegalArgumentException("Failure rate must be between 0 and 100");
        }
        if (slowCallRate < 0.0 || slowCallRate > 100.0) {
            throw new IllegalArgumentException("Slow call rate must be between 0 and 100");
        }
        return new CircuitBreakerMetrics(
            successfulCalls,
            failedCalls,
            slowCalls,
            notPermittedCalls,
            failureRate,
            slowCallRate
        );
    }

    public long successfulCalls() {
        return successfulCalls;
    }

    public long failedCalls() {
        return failedCalls;
    }

    /** Successful plus failed calls in the current window. */
    public long bufferedCalls() {
        return successfulCalls + failedCalls;
    }

    public long slowCalls() {
        return slowCalls;
    }

    public long notPermittedCalls() {
        return notPermittedCalls;
    }

    public double failureRate() {
        return failureRate;
    }

    public double slowCallRate() {
        return slowCallRate;
    }
}
