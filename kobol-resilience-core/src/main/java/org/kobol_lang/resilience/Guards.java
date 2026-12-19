package org.kobol_lang.resilience;

/** Validation helpers shared by the resilience contracts. */
final class Guards {
    private static final int MAX_NAME_LENGTH = 128;

    private Guards() {
    }

    static String text(String value, String label) {
        if (value == null || value.trim().isEmpty()) {
            throw new IllegalArgumentException(label + " is required");
        }
        return value;
    }

    static <T> T nonNull(T value, String label) {
        if (value == null) {
            throw new NullPointerException(label + " is required");
        }
        return value;
    }

    static String name(String value, String label) {
        String candidate = text(value, label);
        if (candidate.length() > MAX_NAME_LENGTH) {
            throw new IllegalArgumentException(
                label + " must be at most " + MAX_NAME_LENGTH + " characters"
            );
        }
        for (int index = 0; index < candidate.length(); index++) {
            char current = candidate.charAt(index);
            if (!isNameCharacter(current)) {
                throw new IllegalArgumentException(
                    label + " contains an unsupported character: '" + current + "'"
                );
            }
        }
        return candidate;
    }

    static int atLeast(int value, int minimum, String label) {
        if (value < minimum) {
            throw new IllegalArgumentException(label + " must be at least " + minimum);
        }
        return value;
    }

    static long atLeast(long value, long minimum, String label) {
        if (value < minimum) {
            throw new IllegalArgumentException(label + " must be at least " + minimum);
        }
        return value;
    }

    static double percentage(double value, String label) {
        if (!isFinite(value) || value <= 0.0 || value > 100.0) {
            throw new IllegalArgumentException(
                label + " must be greater than 0 and at most 100"
            );
        }
        return value;
    }

    static double finite(double value, String label) {
        if (!isFinite(value)) {
            throw new IllegalArgumentException(label + " must be a finite number");
        }
        return value;
    }

    static void notNull(Object value, String label) {
        if (value == null) {
            throw new NullPointerException(label + " is required");
        }
    }

    private static boolean isFinite(double value) {
        return !Double.isNaN(value) && !Double.isInfinite(value);
    }

    private static boolean isNameCharacter(char value) {
        return (value >= 'a' && value <= 'z')
            || (value >= 'A' && value <= 'Z')
            || (value >= '0' && value <= '9')
            || value == '.'
            || value == '_'
            || value == '-'
            || value == ':';
    }
}
