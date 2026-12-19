package org.kobol_lang.resilience;

/** Immutable deadline policy for one guarded call. */
public final class TimeoutPolicy {
    private final long timeoutMillis;

    private TimeoutPolicy(long timeoutMillis) {
        this.timeoutMillis = timeoutMillis;
    }

    /** One second. */
    public static TimeoutPolicy ofDefaults() {
        return ofMillis(1000L);
    }

    public static TimeoutPolicy ofMillis(long timeoutMillis) {
        Guards.atLeast(timeoutMillis, 1L, "Timeout");
        return new TimeoutPolicy(timeoutMillis);
    }

    public long timeoutMillis() {
        return timeoutMillis;
    }
}
