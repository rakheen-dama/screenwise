package za.co.screenwise.core.engine;

import java.util.Objects;

/** Shared argument checks for core value types. Messages name the field, never its value. */
public final class Checks {

    private Checks() {}

    /**
     * Returns {@code value} if it lies in [0, 1], with {@code -0.0} turned into {@code 0.0} so that
     * record equality, which compares doubles bit-wise, treats the two as the same.
     */
    public static double unitInterval(double value, String field) {
        // Written so that NaN fails too.
        if (!(value >= 0.0 && value <= 1.0)) {
            throw new IllegalArgumentException(field + " must be in [0, 1]");
        }
        return value + 0.0;
    }

    public static String nonBlank(String value, String field) {
        Objects.requireNonNull(value, field);
        if (value.isBlank()) {
            throw new IllegalArgumentException(field + " must not be blank");
        }
        return value;
    }
}
