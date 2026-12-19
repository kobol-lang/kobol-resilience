package org.kobol_lang.resilience;

/**
 * Shared rule for a resilience resource name.
 *
 * <p>A name is non-blank, at most 128 characters, and contains only letters,
 * digits, {@code .}, {@code _}, {@code -}, and {@code :}. Adapters must apply
 * the same rule so a name is portable across implementations.
 */
public final class ResilienceNames {
    private ResilienceNames() {
    }

    public static String require(String value) {
        return Guards.name(value, "Resilience name");
    }
}
