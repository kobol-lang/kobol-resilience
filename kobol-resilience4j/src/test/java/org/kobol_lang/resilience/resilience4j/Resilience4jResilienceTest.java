package org.kobol_lang.resilience.resilience4j;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.kobol_lang.resilience.Bulkhead;
import org.kobol_lang.resilience.BulkheadPolicy;
import org.kobol_lang.resilience.CircuitBreaker;
import org.kobol_lang.resilience.CircuitBreakerPolicy;
import org.kobol_lang.resilience.CircuitState;
import org.kobol_lang.resilience.ResilienceCodes;
import org.kobol_lang.resilience.ResilienceErrorCategory;
import org.kobol_lang.resilience.ResilienceException;
import org.kobol_lang.resilience.RetryPolicy;
import org.kobol_lang.resilience.TimeoutPolicy;
import java.io.IOException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

class Resilience4jResilienceTest {
    @Test
    void retryReturnsAfterTransientFailures() throws Exception {
        ExecutorService executor = Executors.newFixedThreadPool(1);
        try {
            Resilience4jResilience resilience = new Resilience4jResilience(executor);
            AtomicInteger attempts = new AtomicInteger();

            String result = resilience.retry(
                "orders",
                RetryPolicy.builder()
                    .maxAttempts(3)
                    .initialDelayMillis(0L)
                    .maxDelayMillis(0L)
                    .multiplier(1.0)
                    .build(),
                () -> {
                    if (attempts.incrementAndGet() < 3) {
                        throw new IOException("temporary");
                    }
                    return "ok";
                }
            );

            assertEquals("ok", result);
            assertEquals(3, attempts.get());
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void retryExhaustionCarriesStableDiagnostics() {
        ExecutorService executor = Executors.newFixedThreadPool(1);
        try {
            Resilience4jResilience resilience = new Resilience4jResilience(executor);
            AtomicInteger attempts = new AtomicInteger();

            ResilienceException failure = assertThrows(
                ResilienceException.class,
                () -> resilience.retry(
                    "orders",
                    RetryPolicy.builder()
                        .maxAttempts(3)
                        .initialDelayMillis(0L)
                        .maxDelayMillis(0L)
                        .multiplier(1.0)
                        .build(),
                    () -> {
                        attempts.incrementAndGet();
                        throw new IOException("offline");
                    }
                )
            );

            assertEquals(ResilienceCodes.RETRY_EXHAUSTED, failure.getCode());
            assertEquals(ResilienceErrorCategory.TRANSIENT, failure.getCategory());
            assertTrue(failure.getMessage().contains("orders"));
            assertTrue(failure.getCause() instanceof IOException);
            assertEquals(3, attempts.get());
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void retryPropagatesFailureThatThePolicyDoesNotMatch() {
        ExecutorService executor = Executors.newFixedThreadPool(1);
        try {
            Resilience4jResilience resilience = new Resilience4jResilience(executor);
            IOException failure = new IOException("do not retry");
            AtomicInteger attempts = new AtomicInteger();

            IOException thrown = assertThrows(
                IOException.class,
                () -> resilience.retry(
                    "orders",
                    RetryPolicy.builder()
                        .retryOn(error -> error instanceof IllegalStateException)
                        .build(),
                    () -> {
                        attempts.incrementAndGet();
                        throw failure;
                    }
                )
            );

            assertSame(failure, thrown);
            assertEquals(1, attempts.get());
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void timeoutReturnsBeforeTheDeadline() throws Exception {
        ExecutorService executor = Executors.newFixedThreadPool(1);
        try {
            Resilience4jResilience resilience = new Resilience4jResilience(executor);

            String result = resilience.timeout(
                "orders",
                TimeoutPolicy.ofMillis(500L),
                () -> "ok"
            );

            assertEquals("ok", result);
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void timeoutReportsAnExceededDeadline() {
        ExecutorService executor = Executors.newFixedThreadPool(1);
        try {
            Resilience4jResilience resilience = new Resilience4jResilience(executor);

            ResilienceException failure = assertThrows(
                ResilienceException.class,
                () -> resilience.timeout(
                    "orders",
                    TimeoutPolicy.ofMillis(50L),
                    () -> {
                        Thread.sleep(2000L);
                        return "late";
                    }
                )
            );

            assertEquals(ResilienceCodes.TIMEOUT_EXCEEDED, failure.getCode());
            assertEquals(ResilienceErrorCategory.TIMEOUT, failure.getCategory());
            assertTrue(failure.getMessage().contains("50"));
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void timeoutPropagatesActionFailureUnchanged() {
        ExecutorService executor = Executors.newFixedThreadPool(1);
        try {
            Resilience4jResilience resilience = new Resilience4jResilience(executor);
            IOException failure = new IOException("failed fast");

            IOException thrown = assertThrows(
                IOException.class,
                () -> resilience.timeout(
                    "orders",
                    TimeoutPolicy.ofMillis(500L),
                    () -> {
                        throw failure;
                    }
                )
            );

            assertSame(failure, thrown);
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void circuitBreakerOpensAndRejectsCalls() throws Exception {
        ExecutorService executor = Executors.newFixedThreadPool(1);
        try {
            Resilience4jResilience resilience = new Resilience4jResilience(executor);
            CircuitBreaker breaker = resilience.circuitBreaker(
                "orders",
                CircuitBreakerPolicy.builder()
                    .slidingWindowSize(4)
                    .minimumNumberOfCalls(2)
                    .failureRateThreshold(50.0)
                    .waitDurationInOpenStateMillis(60000L)
                    .build()
            );

            assertThrows(IOException.class, () -> breaker.execute(() -> {
                throw new IOException("down");
            }));
            assertThrows(IOException.class, () -> breaker.execute(() -> {
                throw new IOException("down");
            }));
            assertEquals(CircuitState.OPEN, breaker.state());

            ResilienceException rejected = assertThrows(
                ResilienceException.class,
                () -> breaker.execute(() -> "never")
            );

            assertEquals(ResilienceCodes.CIRCUIT_OPEN, rejected.getCode());
            assertEquals(ResilienceErrorCategory.OPEN_CIRCUIT, rejected.getCategory());
            assertTrue(breaker.metrics().notPermittedCalls() >= 1L);
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void circuitBreakerCountsSuccessfulAndFailedCalls() throws Exception {
        ExecutorService executor = Executors.newFixedThreadPool(1);
        try {
            Resilience4jResilience resilience = new Resilience4jResilience(executor);
            CircuitBreaker breaker = resilience.circuitBreaker(
                "orders",
                CircuitBreakerPolicy.builder()
                    .slidingWindowSize(10)
                    .minimumNumberOfCalls(10)
                    .build()
            );

            assertEquals("ok", breaker.execute(() -> "ok"));
            assertThrows(IOException.class, () -> breaker.execute(() -> {
                throw new IOException("down");
            }));

            assertEquals(1L, breaker.metrics().successfulCalls());
            assertEquals(1L, breaker.metrics().failedCalls());
            assertEquals(2L, breaker.metrics().bufferedCalls());
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void namedCircuitBreakersAreCached() {
        ExecutorService executor = Executors.newFixedThreadPool(1);
        try {
            Resilience4jResilience resilience = new Resilience4jResilience(executor);
            CircuitBreakerPolicy policy = CircuitBreakerPolicy.ofDefaults();

            CircuitBreaker first = resilience.circuitBreaker("orders", policy);
            CircuitBreaker second = resilience.circuitBreaker("orders", policy);
            CircuitBreaker other = resilience.circuitBreaker("payments", policy);

            assertSame(first, second);
            assertNotSame(first, other);
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void bulkheadRejectsWhenNoPermitIsFree() throws Exception {
        ExecutorService executor = Executors.newFixedThreadPool(2);
        ExecutorService caller = Executors.newSingleThreadExecutor();
        CountDownLatch acquired = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        try {
            Resilience4jResilience resilience = new Resilience4jResilience(executor);
            Bulkhead bulkhead = resilience.bulkhead(
                "orders",
                BulkheadPolicy.builder().maxConcurrentCalls(1).maxWaitMillis(0L).build()
            );

            caller.submit(() -> {
                try {
                    return bulkhead.execute(() -> {
                        acquired.countDown();
                        release.await(5L, TimeUnit.SECONDS);
                        return "held";
                    });
                } catch (Exception failure) {
                    throw new IllegalStateException(failure);
                }
            });

            assertTrue(acquired.await(5L, TimeUnit.SECONDS));
            assertEquals(0, bulkhead.availableConcurrentCalls());

            ResilienceException full = assertThrows(
                ResilienceException.class,
                () -> bulkhead.execute(() -> "never")
            );
            assertEquals(ResilienceCodes.BULKHEAD_FULL, full.getCode());
            assertEquals(ResilienceErrorCategory.CAPACITY, full.getCategory());

            release.countDown();
            caller.shutdown();
            assertTrue(caller.awaitTermination(5L, TimeUnit.SECONDS));
            assertEquals(1, bulkhead.availableConcurrentCalls());
        } finally {
            release.countDown();
            caller.shutdownNow();
            executor.shutdownNow();
        }
    }

    @Test
    void adapterValidatesNamesPoliciesActionsAndExecutor() {
        ExecutorService executor = Executors.newFixedThreadPool(1);
        try {
            Resilience4jResilience resilience = new Resilience4jResilience(executor);

            assertThrows(
                IllegalArgumentException.class,
                () -> resilience.retry("orders create", RetryPolicy.ofDefaults(), () -> "x")
            );
            assertThrows(
                NullPointerException.class,
                () -> resilience.retry("orders", null, () -> "x")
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
            assertThrows(
                NullPointerException.class,
                () -> new Resilience4jResilience(null)
            );
        } finally {
            executor.shutdownNow();
        }
    }
}
