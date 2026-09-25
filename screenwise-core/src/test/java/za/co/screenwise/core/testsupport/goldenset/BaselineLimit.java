package za.co.screenwise.core.testsupport.goldenset;

import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalDouble;

/**
 * One line of the baseline: a metric in one row must stay at or above a minimum, or at or below a
 * maximum. Values are compared after rounding both sides to {@value #DECIMALS} decimal places, so a
 * floating-point hair never flips the gate.
 *
 * @param key the row
 * @param metric what is limited
 * @param minimum the lowest acceptable value, for metrics where higher is better
 * @param maximum the highest acceptable value, for the error rates
 */
public record BaselineLimit(CellKey key, Metric metric, OptionalDouble minimum, OptionalDouble maximum) {

    static final int DECIMALS = 4;

    public BaselineLimit {
        Objects.requireNonNull(key, "key");
        Objects.requireNonNull(metric, "metric");
        Objects.requireNonNull(minimum, "minimum");
        Objects.requireNonNull(maximum, "maximum");
        if (minimum.isPresent() == maximum.isPresent()) {
            throw new IllegalArgumentException("a limit has exactly one of minimum and maximum");
        }
        if (metric.isVerdictLevel() && !key.isAllCategories()) {
            throw new IllegalArgumentException(metric.jsonName() + " is only defined for category ALL");
        }
    }

    /**
     * Returns why this limit fails, or empty when it holds.
     *
     * @param value the run's value for the row and metric
     * @param rowExists whether the run had any item in the row
     */
    Optional<String> check(OptionalDouble value, boolean rowExists) {
        String subject = metric.jsonName() + " for " + key.subject() + " in " + key.language();
        if (!rowExists) {
            return Optional.of(subject + " has no items in this run");
        }
        if (value.isEmpty()) {
            return Optional.of(subject + " is undefined in this run (nothing to divide by)");
        }
        double actual = round(value.getAsDouble());
        if (minimum.isPresent() && actual < round(minimum.getAsDouble())) {
            return Optional.of(subject + " is " + format(actual) + ", below the baseline minimum "
                    + format(minimum.getAsDouble()));
        }
        if (maximum.isPresent() && actual > round(maximum.getAsDouble())) {
            return Optional.of(subject + " is " + format(actual) + ", above the baseline maximum "
                    + format(maximum.getAsDouble()));
        }
        return Optional.empty();
    }

    static double round(double value) {
        double scale = Math.pow(10, DECIMALS);
        return Math.round(value * scale) / scale;
    }

    static String format(double value) {
        return String.format(Locale.ROOT, "%." + DECIMALS + "f", value);
    }
}
