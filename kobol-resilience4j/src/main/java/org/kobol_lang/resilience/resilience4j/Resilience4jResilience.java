package org.kobol_lang.resilience.resilience4j;

import org.kobol_lang.resilience.Bulkhead;
import org.kobol_lang.resilience.BulkheadPolicy;
import org.kobol_lang.resilience.CircuitBreaker;
import org.kobol_lang.resilience.CircuitBreakerMetrics;
import org.kobol_lang.resilience.CircuitBreakerPolicy;
import org.kobol_lang.resilience.CircuitState;
import org.kobol_lang.resilience.Resilience;
import org.kobol_lang.resilience.ResilienceCodes;
import org.kobol_lang.resilience.ResilienceErrorCategory;
import org.kobol_lang.resilience.ResilienceException;
import org.kobol_lang.resilience.ResilienceNames;
import org.kobol_lang.resilience.ResilientCall;
import org.kobol_lang.resilience.RetryPolicy;
import org.kobol_lang.resilience.TimeoutPolicy;
import io.github.resilience4j.bulkhead.BulkheadFullException;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.core.IntervalFunction;
import io.github.resilience4j.retry.RetryConfig;
import io.github.resilience4j.timelimiter.TimeLimiter;
import io.github.resilience4j.timelimiter.TimeLimiterConfig;
import java.time.Duration;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeoutException;

/**
 * Resilience4j 2.4 implementation of the Kobol resilience contracts.
 *
 * <p>Retry and timeout guard one call. Circuit breakers and bulkheads are cached
 * by name; the first policy registered for a name wins, so create them once at
 * startup. The caller owns the executor used for timeouts.
 *
 * <p>A rejected circuit breaker, a full bulkhead, an exceeded deadline, and an
 * exhausted retry are reported as {@link ResilienceException} with a stable
 * code. A failure that the policy does not retry, and a failure recorded by the
 * circuit breaker, propagate unchanged.
 */
public final class Resilience4jResilience implements Resilience {
    private final ExecutorService timeoutExecutor;
    private final ConcurrentMap<String, CircuitBreaker> circuitBreakers =
        new ConcurrentHashMap<String, CircuitBreaker>();
    private final ConcurrentMap<String, Bulkhead> bulkheads =
        new ConcurrentHashMap<String, Bulkhead>();

    /**
     * Creates an adapter.
     *
     * @param timeoutExecutor executor for timed calls; the caller keeps ownership
     */
    public Resilience4jResilience(ExecutorService timeoutExecutor) {
        this.timeoutExecutor = Objects.requireNonNull(
            timeoutExecutor,
            "Timeout executor is required"
        );
    }

    @Override
    public <T> T retry(String name, RetryPolicy policy, ResilientCall<T> action)
        throws Exception {
        String checkedName = ResilienceNames.require(name);
        Objects.requireNonNull(policy, "Retry policy");
        Objects.requireNonNull(action, "Resilient action");

        io.github.resilience4j.retry.Retry retry =
            io.github.resilience4j.retry.Retry.of(checkedName, retryConfig(policy));
        try {
            return retry.executeCallable(action::call);
        } catch (Exception failure) {
            if (!policy.shouldRetry(failure)) {
                throw failure;
            }
            throw ResilienceException.of(
                ResilienceCodes.RETRY_EXHAUSTED,
                ResilienceErrorCategory.TRANSIENT,
                "Retry '" + checkedName + "' exhausted after "
                    + policy.maxAttempts()
                    + (policy.maxAttempts() == 1 ? " attempt" : " attempts"),
                "Check the dependency health or raise the attempt budget",
                failure
            );
        }
    }

    @Override
    public <T> T timeout(String name, TimeoutPolicy policy, ResilientCall<T> action)
        throws Exception {
        String checkedName = ResilienceNames.require(name);
        Objects.requireNonNull(policy, "Timeout policy");
        Objects.requireNonNull(action, "Resilient action");

        TimeLimiter limiter = TimeLimiter.of(
            checkedName,
            TimeLimiterConfig.custom()
                .timeoutDuration(Duration.ofMillis(policy.timeoutMillis()))
                .cancelRunningFuture(true)
                .build()
        );

        try {
            return limiter.executeFutureSupplier(
                () -> timeoutExecutor.submit(() -> {
                    try {
                        return action.call();
                    } catch (Exception failure) {
                        throw new ActionFailure(failure);
                    }
                })
            );
        } catch (TimeoutException deadline) {
            throw ResilienceException.of(
                ResilienceCodes.TIMEOUT_EXCEEDED,
                ResilienceErrorCategory.TIMEOUT,
                "Timeout '" + checkedName + "' exceeded "
                    + policy.timeoutMillis() + " ms",
                "Raise the deadline or remove the blocking call",
                deadline
            );
        } catch (ActionFailure failure) {
            throw failure.failure();
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw interrupted;
        }
    }

    @Override
    public CircuitBreaker circuitBreaker(String name, CircuitBreakerPolicy policy) {
        final String checkedName = ResilienceNames.require(name);
        Objects.requireNonNull(policy, "Circuit breaker policy");
        return circuitBreakers.computeIfAbsent(
            checkedName,
            key -> new Resilience4jCircuitBreaker(
                key,
                io.github.resilience4j.circuitbreaker.CircuitBreaker.of(
                    key,
                    circuitBreakerConfig(policy)
                )
            )
        );
    }

    @Override
    public Bulkhead bulkhead(String name, BulkheadPolicy policy) {
        final String checkedName = ResilienceNames.require(name);
        Objects.requireNonNull(policy, "Bulkhead policy");
        return bulkheads.computeIfAbsent(
            checkedName,
            key -> new Resilience4jBulkhead(
                key,
                io.github.resilience4j.bulkhead.Bulkhead.of(
                    key,
                    io.github.resilience4j.bulkhead.BulkheadConfig.custom()
                        .maxConcurrentCalls(policy.maxConcurrentCalls())
                        .maxWaitDuration(Duration.ofMillis(policy.maxWaitMillis()))
                        .build()
                )
            )
        );
    }

    private static RetryConfig retryConfig(RetryPolicy policy) {
        return RetryConfig.<Object>custom()
            .maxAttempts(policy.maxAttempts())
            .intervalFunction(intervalFunction(policy))
            .retryOnException(policy::shouldRetry)
            .build();
    }

    private static IntervalFunction intervalFunction(RetryPolicy policy) {
        // Resilience4j rejects a zero interval, but the contract uses zero to mean
        // "retry immediately". Return a constant zero instead of raising the delay.
        if (policy.initialDelayMillis() == 0L) {
            return attempt -> 0L;
        }
        if (policy.jitterFactor() > 0.0) {
            return IntervalFunction.ofExponentialRandomBackoff(
                policy.initialDelayMillis(),
                policy.multiplier(),
                policy.jitterFactor(),
                policy.maxDelayMillis()
            );
        }
        return IntervalFunction.ofExponentialBackoff(
            policy.initialDelayMillis(),
            policy.multiplier(),
            policy.maxDelayMillis()
        );
    }

    private static io.github.resilience4j.circuitbreaker.CircuitBreakerConfig
        circuitBreakerConfig(CircuitBreakerPolicy policy) {
        return io.github.resilience4j.circuitbreaker.CircuitBreakerConfig.custom()
            .slidingWindowSize(policy.slidingWindowSize())
            .minimumNumberOfCalls(policy.minimumNumberOfCalls())
            .failureRateThreshold((float) policy.failureRateThreshold())
            .slowCallRateThreshold((float) policy.slowCallRateThreshold())
            .slowCallDurationThreshold(Duration.ofMillis(policy.slowCallDurationMillis()))
            .waitDurationInOpenState(
                Duration.ofMillis(policy.waitDurationInOpenStateMillis())
            )
            .permittedNumberOfCallsInHalfOpenState(
                policy.permittedNumberOfCallsInHalfOpenState()
            )
            .build();
    }

    private static double normaliseRate(float rate) {
        return rate < 0.0f ? 0.0 : (double) rate;
    }

    /** Wraps an action failure so a deadline is the only {@link TimeoutException}. */
    private static final class ActionFailure extends RuntimeException {
        private static final long serialVersionUID = 1L;

        private final Exception failure;

        private ActionFailure(Exception failure) {
            super(null, failure, false, false);
            this.failure = failure;
        }

        private Exception failure() {
            return failure;
        }
    }

    private static final class Resilience4jCircuitBreaker implements CircuitBreaker {
        private final String name;
        private final io.github.resilience4j.circuitbreaker.CircuitBreaker delegate;

        private Resilience4jCircuitBreaker(
            String name,
            io.github.resilience4j.circuitbreaker.CircuitBreaker delegate
        ) {
            this.name = name;
            this.delegate = delegate;
        }

        @Override
        public String name() {
            return name;
        }

        @Override
        public <T> T execute(ResilientCall<T> action) throws Exception {
            Objects.requireNonNull(action, "Resilient action");
            try {
                return delegate.executeCallable(action::call);
            } catch (CallNotPermittedException rejected) {
                throw ResilienceException.of(
                    ResilienceCodes.CIRCUIT_OPEN,
                    ResilienceErrorCategory.OPEN_CIRCUIT,
                    "Circuit breaker '" + name + "' is open",
                    "Wait for the open-state duration or reset the breaker",
                    rejected
                );
            }
        }

        @Override
        public CircuitState state() {
            switch (delegate.getState()) {
                case OPEN:
                case FORCED_OPEN:
                    return CircuitState.OPEN;
                case HALF_OPEN:
                    return CircuitState.HALF_OPEN;
                default:
                    return CircuitState.CLOSED;
            }
        }

        @Override
        public CircuitBreakerMetrics metrics() {
            io.github.resilience4j.circuitbreaker.CircuitBreaker.Metrics snapshot =
                delegate.getMetrics();
            return CircuitBreakerMetrics.of(
                snapshot.getNumberOfSuccessfulCalls(),
                snapshot.getNumberOfFailedCalls(),
                snapshot.getNumberOfSlowCalls(),
                snapshot.getNumberOfNotPermittedCalls(),
                normaliseRate(snapshot.getFailureRate()),
                normaliseRate(snapshot.getSlowCallRate())
            );
        }

        @Override
        public void reset() {
            delegate.reset();
        }
    }

    private static final class Resilience4jBulkhead implements Bulkhead {
        private final String name;
        private final io.github.resilience4j.bulkhead.Bulkhead delegate;

        private Resilience4jBulkhead(
            String name,
            io.github.resilience4j.bulkhead.Bulkhead delegate
        ) {
            this.name = name;
            this.delegate = delegate;
        }

        @Override
        public String name() {
            return name;
        }

        @Override
        public <T> T execute(ResilientCall<T> action) throws Exception {
            Objects.requireNonNull(action, "Resilient action");
            try {
                return delegate.executeCallable(action::call);
            } catch (BulkheadFullException full) {
                throw ResilienceException.of(
                    ResilienceCodes.BULKHEAD_FULL,
                    ResilienceErrorCategory.CAPACITY,
                    "Bulkhead '" + name + "' is full",
                    "Wait for a permit or raise max concurrent calls",
                    full
                );
            }
        }

        @Override
        public int availableConcurrentCalls() {
            return delegate.getMetrics().getAvailableConcurrentCalls();
        }
    }
}
