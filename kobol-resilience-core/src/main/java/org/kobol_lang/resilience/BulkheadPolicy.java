package org.kobol_lang.resilience;

/** Immutable bulkhead policy for bounded concurrency. */
public final class BulkheadPolicy {
    private final int maxConcurrentCalls;
    private final long maxWaitMillis;

    private BulkheadPolicy(int maxConcurrentCalls, long maxWaitMillis) {
        this.maxConcurrentCalls = maxConcurrentCalls;
        this.maxWaitMillis = maxWaitMillis;
    }

    /** 25 concurrent calls and no wait. */
    public static BulkheadPolicy ofDefaults() {
        return builder().build();
    }

    public static Builder builder() {
        return new Builder();
    }

    public int maxConcurrentCalls() {
        return maxConcurrentCalls;
    }

    public long maxWaitMillis() {
        return maxWaitMillis;
    }

    /** Mutable builder; {@link #build()} validates the complete policy. */
    public static final class Builder {
        private int maxConcurrentCalls = 25;
        private long maxWaitMillis = 0L;

        private Builder() {
        }

        public Builder maxConcurrentCalls(int value) {
            this.maxConcurrentCalls = value;
            return this;
        }

        public Builder maxWaitMillis(long value) {
            this.maxWaitMillis = value;
            return this;
        }

        public BulkheadPolicy build() {
            Guards.atLeast(maxConcurrentCalls, 1, "Max concurrent calls");
            Guards.atLeast(maxWaitMillis, 0L, "Max wait");
            return new BulkheadPolicy(maxConcurrentCalls, maxWaitMillis);
        }
    }
}
