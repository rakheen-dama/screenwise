package za.co.screenwise.core.engine;

import java.util.Objects;

/** Shared argument checks for the value types in this package. Messages name the field, never its value. */
final class Checks {

    private Checks() {}

    /**
     * Returns {@code value} if it lies in [0, 1], with {@code -0.0} turned into {@code 0.0} so that
     * record equality, which compares doubles bit-wise, treats the two as the same.
     */
    static double unitInterval(double value, String field) {
        // Written so that NaN fails too.
        if (!(value >= 0.0 && value <= 1.0)) {
            throw new IllegalArgumentException(field + " must be in [0, 1]");
        }
        return value + 0.0;
    }

    static String nonBlank(String value, String field) {
        Objects.requireNonNull(value, field);
        if (value.isBlank()) {
            throw new IllegalArgumentException(field + " must not be blank");
        }
        return value;
    }
}
