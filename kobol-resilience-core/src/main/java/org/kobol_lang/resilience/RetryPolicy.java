package org.kobol_lang.resilience;

import java.util.function.Predicate;

/**
 * Immutable retry policy.
 *
 * <p>Delays grow geometrically: {@code initialDelayMillis * multiplier^n}, capped
 * at {@code maxDelayMillis}. A positive {@code jitterFactor} scales each delay by
 * a random value in {@code [1 - jitterFactor, 1]}. The retry predicate never
 * sees an {@link Error}; those always propagate immediately.
 */
public final class RetryPolicy {
    private static final Predicate<Throwable> RETRY_ALL = new Predicate<Throwable>() {
        @Override
        public boolean test(Throwable error) {
            return true;
        }
    };

    private final int maxAttempts;
    private final long initialDelayMillis;
    private final double multiplier;
    private final long maxDelayMillis;
    private final double jitterFactor;
    private final Predicate<Throwable> retryOn;

    private RetryPolicy(Builder builder) {
        this.maxAttempts = builder.maxAttempts;
        this.initialDelayMillis = builder.initialDelayMillis;
        this.multiplier = builder.multiplier;
        this.maxDelayMillis = builder.maxDelayMillis;
        this.jitterFactor = builder.jitterFactor;
        this.retryOn = builder.retryOn;
    }

    public static Builder builder() {
        return new Builder();
    }

    /** Three attempts, 200 ms base delay, doubling, capped at 2 s. */
    public static RetryPolicy ofDefaults() {
        return builder().build();
    }

    /** Total attempts, including the first call. */
    public int maxAttempts() {
        return maxAttempts;
    }

    public long initialDelayMillis() {
        return initialDelayMillis;
    }

    public double multiplier() {
        return multiplier;
    }

    public long maxDelayMillis() {
        return maxDelayMillis;
    }

    public double jitterFactor() {
        return jitterFactor;
    }

    /** Whether a failed attempt may run again. {@link Error} never retries. */
    public boolean shouldRetry(Throwable error) {
        Guards.nonNull(error, "Retry error");
        return !(error instanceof Error) && retryOn.test(error);
    }

    /** Mutable builder; {@link #build()} validates the complete policy. */
    public static final class Builder {
        private int maxAttempts = 3;
        private long initialDelayMillis = 200L;
        private double multiplier = 2.0;
        private long maxDelayMillis = 2000L;
        private double jitterFactor = 0.0;
        private Predicate<Throwable> retryOn = RETRY_ALL;

        private Builder() {
        }

        public Builder maxAttempts(int value) {
            this.maxAttempts = value;
            return this;
        }

        public Builder initialDelayMillis(long value) {
            this.initialDelayMillis = value;
            return this;
        }

        public Builder multiplier(double value) {
            this.multiplier = value;
            return this;
        }

        public Builder maxDelayMillis(long value) {
            this.maxDelayMillis = value;
            return this;
        }

        public Builder jitterFactor(double value) {
            this.jitterFactor = value;
            return this;
        }

        public Builder retryOn(Predicate<Throwable> value) {
            this.retryOn = Guards.nonNull(value, "Retry predicate");
            return this;
        }

        public RetryPolicy build() {
            Guards.atLeast(maxAttempts, 1, "Max attempts");
            Guards.atLeast(initialDelayMillis, 0L, "Initial delay");
            Guards.finite(multiplier, "Multiplier");
            if (multiplier < 1.0) {
                throw new IllegalArgumentException("Multiplier must be at least 1.0");
            }
            Guards.atLeast(maxDelayMillis, initialDelayMillis, "Max delay");
            if (!isValidJitter(jitterFactor)) {
                throw new IllegalArgumentException(
                    "Jitter factor must be between 0.0 and 1.0"
                );
            }
            return new RetryPolicy(this);
        }

        private static boolean isValidJitter(double value) {
            return !Double.isNaN(value)
                && !Double.isInfinite(value)
                && value >= 0.0
                && value <= 1.0;
        }
    }
}
