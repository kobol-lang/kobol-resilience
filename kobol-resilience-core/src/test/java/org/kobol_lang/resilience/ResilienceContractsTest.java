package org.kobol_lang.resilience;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

class ResilienceContractsTest {
    @Test
    void retryPolicyRejectsOutOfRangeValues() {
        assertThrows(
            IllegalArgumentException.class,
            () -> RetryPolicy.builder().maxAttempts(0).build()
        );
        assertThrows(
            IllegalArgumentException.class,
            () -> RetryPolicy.builder().initialDelayMillis(-1L).build()
        );
        assertThrows(
            IllegalArgumentException.class,
            () -> RetryPolicy.builder().multiplier(0.5).build()
        );
        assertThrows(
            IllegalArgumentException.class,
            () -> RetryPolicy.builder().multiplier(Double.NaN).build()
        );
        assertThrows(
            IllegalArgumentException.class,
            () -> RetryPolicy.builder()
                .initialDelayMillis(500L)
                .maxDelayMillis(100L)
                .build()
        );
        assertThrows(
            IllegalArgumentException.class,
            () -> RetryPolicy.builder().jitterFactor(1.5).build()
        );
    }

    @Test
    void retryPolicyDefaultsAndPredicate() {
        RetryPolicy policy = RetryPolicy.ofDefaults();

        assertEquals(3, policy.maxAttempts());
        assertEquals(200L, policy.initialDelayMillis());
        assertEquals(2.0, policy.multiplier());
        assertEquals(2000L, policy.maxDelayMillis());
        assertEquals(0.0, policy.jitterFactor());
        assertTrue(policy.shouldRetry(new IOException("temporary")));
        assertFalse(policy.shouldRetry(new OutOfMemoryError()));
    }

    @Test
    void retryPolicyHonoursCustomPredicateAndRejectsNull() {
        RetryPolicy policy = RetryPolicy.builder()
            .retryOn(error -> error instanceof IllegalStateException)
            .build();

        assertTrue(policy.shouldRetry(new IllegalStateException("retry")));
        assertFalse(policy.shouldRetry(new IOException("stop")));
        assertThrows(
            NullPointerException.class,
            () -> RetryPolicy.builder().retryOn(null)
        );
        assertThrows(NullPointerException.class, () -> policy.shouldRetry(null));
    }

    @Test
    void timeoutPolicyRequiresPositiveDeadline() {
        assertEquals(1000L, TimeoutPolicy.ofDefaults().timeoutMillis());
        assertEquals(250L, TimeoutPolicy.ofMillis(250L).timeoutMillis());
        assertThrows(IllegalArgumentException.class, () -> TimeoutPolicy.ofMillis(0L));
        assertThrows(IllegalArgumentException.class, () -> TimeoutPolicy.ofMillis(-1L));
    }

    @Test
    void circuitBreakerPolicyDefaultsAreValid() {
        CircuitBreakerPolicy policy = CircuitBreakerPolicy.ofDefaults();

        assertEquals(100, policy.slidingWindowSize());
        assertEquals(10, policy.minimumNumberOfCalls());
        assertEquals(50.0, policy.failureRateThreshold());
        assertEquals(100.0, policy.slowCallRateThreshold());
        assertEquals(60000L, policy.slowCallDurationMillis());
        assertEquals(60000L, policy.waitDurationInOpenStateMillis());
        assertEquals(10, policy.permittedNumberOfCallsInHalfOpenState());
    }

    @Test
    void circuitBreakerPolicyRejectsInconsistentValues() {
        assertThrows(
            IllegalArgumentException.class,
            () -> CircuitBreakerPolicy.builder()
                .slidingWindowSize(5)
                .minimumNumberOfCalls(6)
                .build()
        );
        assertThrows(
            IllegalArgumentException.class,
            () -> CircuitBreakerPolicy.builder().failureRateThreshold(0.0).build()
        );
        assertThrows(
            IllegalArgumentException.class,
            () -> CircuitBreakerPolicy.builder().failureRateThreshold(101.0).build()
        );
        assertThrows(
            IllegalArgumentException.class,
            () -> CircuitBreakerPolicy.builder().slowCallRateThreshold(0.0).build()
        );
        assertThrows(
            IllegalArgumentException.class,
            () -> CircuitBreakerPolicy.builder().waitDurationInOpenStateMillis(0L).build()
        );
        assertThrows(
            IllegalArgumentException.class,
            () -> CircuitBreakerPolicy.builder()
                .permittedNumberOfCallsInHalfOpenState(0)
                .build()
        );
    }

    @Test
    void bulkheadPolicyDefaultsAndValidation() {
        BulkheadPolicy defaults = BulkheadPolicy.ofDefaults();

        assertEquals(25, defaults.maxConcurrentCalls());
        assertEquals(0L, defaults.maxWaitMillis());
        assertEquals(
            4,
            BulkheadPolicy.builder().maxConcurrentCalls(4).maxWaitMillis(50L).build()
                .maxConcurrentCalls()
        );
        assertThrows(
            IllegalArgumentException.class,
            () -> BulkheadPolicy.builder().maxConcurrentCalls(0).build()
        );
        assertThrows(
            IllegalArgumentException.class,
            () -> BulkheadPolicy.builder().maxWaitMillis(-1L).build()
        );
    }

    @Test
    void namesRejectBlankWhitespaceUnsupportedAndOversizedValues() throws Exception {
        Resilience resilience = Resilience.noop();
        RetryPolicy policy = RetryPolicy.ofDefaults();

        assertThrows(
            IllegalArgumentException.class,
            () -> resilience.retry("  ", policy, () -> "never")
        );
        assertThrows(
            IllegalArgumentException.class,
            () -> resilience.retry("orders create", policy, () -> "never")
        );
        assertThrows(
            IllegalArgumentException.class,
            () -> resilience.retry("orders/create", policy, () -> "never")
        );
        assertThrows(
            IllegalArgumentException.class,
            () -> resilience.retry(repeat('a', 129), policy, () -> "never")
        );
        assertEquals("ok", resilience.retry("orders.create:eu", policy, () -> "ok"));
    }

    @Test
    void circuitBreakerMetricsAreValidatedAndDerived() {
        CircuitBreakerMetrics metrics =
            CircuitBreakerMetrics.of(3L, 2L, 1L, 4L, 40.0, 20.0);

        assertEquals(5L, metrics.bufferedCalls());
        assertEquals(4L, metrics.notPermittedCalls());
        assertEquals(40.0, metrics.failureRate());
        assertEquals(0L, CircuitBreakerMetrics.empty().bufferedCalls());
        assertThrows(
            IllegalArgumentException.class,
            () -> CircuitBreakerMetrics.of(-1L, 0L, 0L, 0L, 0.0, 0.0)
        );
        assertThrows(
            IllegalArgumentException.class,
            () -> CircuitBreakerMetrics.of(0L, 0L, 0L, 0L, 101.0, 0.0)
        );
    }

    @Test
    void exceptionCarriesStableDiagnostics() {
        IllegalStateException cause = new IllegalStateException("downstream");
        ResilienceException failure = ResilienceException.of(
            ResilienceCodes.RETRY_EXHAUSTED,
            ResilienceErrorCategory.TRANSIENT,
            "Retry 'orders' exhausted",
            "Check the dependency health",
            cause
        );

        assertEquals(ResilienceCodes.RETRY_EXHAUSTED, failure.getCode());
        assertEquals(ResilienceErrorCategory.TRANSIENT, failure.getCategory());
        assertEquals("Check the dependency health", failure.getRemediation());
        assertSame(cause, failure.getCause());
    }

    @Test
    void noopRetryRunsOnceAndReturnsResult() throws Exception {
        AtomicInteger attempts = new AtomicInteger();

        String result = Resilience.noop().retry(
            "orders",
            RetryPolicy.ofDefaults(),
            () -> {
                attempts.incrementAndGet();
                return "ok";
            }
        );

        assertEquals("ok", result);
        assertEquals(1, attempts.get());
    }

    @Test
    void noopPropagatesCheckedFailure() {
        IOException failure = new IOException("offline");

        IOException thrown = assertThrows(
            IOException.class,
            () -> Resilience.noop().timeout(
                "orders",
                TimeoutPolicy.ofDefaults(),
                () -> {
                    throw failure;
                }
            )
        );

        assertSame(failure, thrown);
    }

    @Test
    void noopCircuitBreakerStaysClosedAndRecordsNothing() throws Exception {
        CircuitBreaker breaker = Resilience.noop()
            .circuitBreaker("orders", CircuitBreakerPolicy.ofDefaults());

        assertEquals("orders", breaker.name());
        assertEquals(CircuitState.CLOSED, breaker.state());
        assertEquals("ok", breaker.execute(() -> "ok"));
        assertEquals(0L, breaker.metrics().bufferedCalls());
        breaker.reset();
        assertEquals(CircuitState.CLOSED, breaker.state());
    }

    @Test
    void noopBulkheadIsUnbounded() throws Exception {
        Bulkhead bulkhead = Resilience.noop()
            .bulkhead("orders", BulkheadPolicy.ofDefaults());

        assertEquals("orders", bulkhead.name());
        assertEquals(Integer.MAX_VALUE, bulkhead.availableConcurrentCalls());
        assertEquals("ok", bulkhead.execute(() -> "ok"));
    }

    @Test
    void noopRejectsNullActionPolicyAndAdapterArguments() {
        Resilience resilience = Resilience.noop();

        assertThrows(
            NullPointerException.class,
            () -> resilience.retry("orders", null, () -> "never")
        );
        assertThrows(
            NullPointerException.class,
            () -> resilience.retry("orders", RetryPolicy.ofDefaults(), null)
        );
        assertThrows(
            NullPointerException.class,
            () -> resilience.circuitBreaker("orders", null)
        );
        assertThrows(
            NullPointerException.class,
            () -> resilience.bulkhead("orders", null)
        );
    }

    private static String repeat(char value, int count) {
        StringBuilder builder = new StringBuilder(count);
        for (int index = 0; index < count; index++) {
            builder.append(value);
        }
        return builder.toString();
    }
}
