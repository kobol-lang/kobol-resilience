package org.kobol_lang.resilience;

/**
 * Fail-open resilience implementation used when no adapter is installed.
 *
 * <p>Every method validates its input, then runs the action once. It adds no
 * retry, deadline, circuit breaker, or concurrency limit.
 */
final class NoopResilience implements Resilience {
    static final Resilience INSTANCE = new NoopResilience();

    private NoopResilience() {
    }

    @Override
    public <T> T retry(String name, RetryPolicy policy, ResilientCall<T> action)
        throws Exception {
        Guards.name(name, "Retry name");
        Guards.nonNull(policy, "Retry policy");
        return call(action);
    }

    @Override
    public <T> T timeout(String name, TimeoutPolicy policy, ResilientCall<T> action)
        throws Exception {
        Guards.name(name, "Timeout name");
        Guards.nonNull(policy, "Timeout policy");
        return call(action);
    }

    @Override
    public CircuitBreaker circuitBreaker(String name, CircuitBreakerPolicy policy) {
        Guards.name(name, "Circuit breaker name");
        Guards.nonNull(policy, "Circuit breaker policy");
        return new NoopCircuitBreaker(name);
    }

    @Override
    public Bulkhead bulkhead(String name, BulkheadPolicy policy) {
        Guards.name(name, "Bulkhead name");
        Guards.nonNull(policy, "Bulkhead policy");
        return new NoopBulkhead(name);
    }

    private static <T> T call(ResilientCall<T> action) throws Exception {
        Guards.nonNull(action, "Resilient action");
        return action.call();
    }

    private static final class NoopCircuitBreaker implements CircuitBreaker {
        private final String name;

        private NoopCircuitBreaker(String name) {
            this.name = name;
        }

        @Override
        public String name() {
            return name;
        }

        @Override
        public <T> T execute(ResilientCall<T> action) throws Exception {
            return call(action);
        }

        @Override
        public CircuitState state() {
            return CircuitState.CLOSED;
        }

        @Override
        public CircuitBreakerMetrics metrics() {
            return CircuitBreakerMetrics.empty();
        }

        @Override
        public void reset() {
            // Nothing is recorded.
        }
    }

    private static final class NoopBulkhead implements Bulkhead {
        private final String name;

        private NoopBulkhead(String name) {
            this.name = name;
        }

        @Override
        public String name() {
            return name;
        }

        @Override
        public <T> T execute(ResilientCall<T> action) throws Exception {
            return call(action);
        }

        @Override
        public int availableConcurrentCalls() {
            return Integer.MAX_VALUE;
        }
    }
}
