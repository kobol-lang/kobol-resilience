package org.kobol_lang.resilience;

/**
 * Immutable circuit breaker policy.
 *
 * <p>The breaker opens when the failure rate or the slow-call rate reaches its
 * threshold after the minimum number of calls. It then rejects calls until the
 * open-state wait elapses, and permits a bounded number of probes in the
 * half-open state.
 */
public final class CircuitBreakerPolicy {
    private final int slidingWindowSize;
    private final int minimumNumberOfCalls;
    private final double failureRateThreshold;
    private final double slowCallRateThreshold;
    private final long slowCallDurationMillis;
    private final long waitDurationInOpenStateMillis;
    private final int permittedNumberOfCallsInHalfOpenState;

    private CircuitBreakerPolicy(Builder builder) {
        this.slidingWindowSize = builder.slidingWindowSize;
        this.minimumNumberOfCalls = builder.minimumNumberOfCalls;
        this.failureRateThreshold = builder.failureRateThreshold;
        this.slowCallRateThreshold = builder.slowCallRateThreshold;
        this.slowCallDurationMillis = builder.slowCallDurationMillis;
        this.waitDurationInOpenStateMillis = builder.waitDurationInOpenStateMillis;
        this.permittedNumberOfCallsInHalfOpenState =
            builder.permittedNumberOfCallsInHalfOpenState;
    }

    public static Builder builder() {
        return new Builder();
    }

    /** A 100-call window, 10 minimum calls, 50% failure rate, 60 s open state. */
    public static CircuitBreakerPolicy ofDefaults() {
        return builder().build();
    }

    public int slidingWindowSize() {
        return slidingWindowSize;
    }

    public int minimumNumberOfCalls() {
        return minimumNumberOfCalls;
    }

    public double failureRateThreshold() {
        return failureRateThreshold;
    }

    public double slowCallRateThreshold() {
        return slowCallRateThreshold;
    }

    public long slowCallDurationMillis() {
        return slowCallDurationMillis;
    }

    public long waitDurationInOpenStateMillis() {
        return waitDurationInOpenStateMillis;
    }

    public int permittedNumberOfCallsInHalfOpenState() {
        return permittedNumberOfCallsInHalfOpenState;
    }

    /** Mutable builder; {@link #build()} validates the complete policy. */
    public static final class Builder {
        private int slidingWindowSize = 100;
        private int minimumNumberOfCalls = 10;
        private double failureRateThreshold = 50.0;
        private double slowCallRateThreshold = 100.0;
        private long slowCallDurationMillis = 60000L;
        private long waitDurationInOpenStateMillis = 60000L;
        private int permittedNumberOfCallsInHalfOpenState = 10;

        private Builder() {
        }

        public Builder slidingWindowSize(int value) {
            this.slidingWindowSize = value;
            return this;
        }

        public Builder minimumNumberOfCalls(int value) {
            this.minimumNumberOfCalls = value;
            return this;
        }

        public Builder failureRateThreshold(double value) {
            this.failureRateThreshold = value;
            return this;
        }

        public Builder slowCallRateThreshold(double value) {
            this.slowCallRateThreshold = value;
            return this;
        }

        public Builder slowCallDurationMillis(long value) {
            this.slowCallDurationMillis = value;
            return this;
        }

        public Builder waitDurationInOpenStateMillis(long value) {
            this.waitDurationInOpenStateMillis = value;
            return this;
        }

        public Builder permittedNumberOfCallsInHalfOpenState(int value) {
            this.permittedNumberOfCallsInHalfOpenState = value;
            return this;
        }

        public CircuitBreakerPolicy build() {
            Guards.atLeast(slidingWindowSize, 1, "Sliding window size");
            Guards.atLeast(minimumNumberOfCalls, 1, "Minimum number of calls");
            if (minimumNumberOfCalls > slidingWindowSize) {
                throw new IllegalArgumentException(
                    "Minimum number of calls must not exceed the sliding window size"
                );
            }
            Guards.percentage(failureRateThreshold, "Failure rate threshold");
            Guards.percentage(slowCallRateThreshold, "Slow call rate threshold");
            Guards.atLeast(slowCallDurationMillis, 0L, "Slow call duration");
            Guards.atLeast(waitDurationInOpenStateMillis, 1L, "Open-state wait duration");
            Guards.atLeast(
                permittedNumberOfCallsInHalfOpenState,
                1,
                "Permitted half-open calls"
            );
            return new CircuitBreakerPolicy(this);
        }
    }
}
