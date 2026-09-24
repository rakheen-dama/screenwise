package za.co.screenwise.core.testsupport.goldenset;

import java.util.OptionalDouble;

/**
 * The counts behind one row of metrics. For a category row the verdict counts are zero and the
 * verdict metrics undefined.
 *
 * @param key which row
 * @param items items counted in this row: for a category row, items that expected or got the category
 * @param truePositives expected the category and a finding met the expectation
 * @param falsePositives did not expect the category but got a finding of it
 * @param falseNegatives expected the category and no finding met the expectation
 * @param resolved items answered ALLOW or BLOCK
 * @param observedAllow items answered ALLOW
 * @param falseAllows items answered ALLOW whose expected verdict was not ALLOW
 * @param observedBlock items answered BLOCK
 * @param falseBlocks items answered BLOCK whose expected verdict was not BLOCK
 */
public record Cell(
        CellKey key,
        int items,
        int truePositives,
        int falsePositives,
        int falseNegatives,
        int resolved,
        int observedAllow,
        int falseAllows,
        int observedBlock,
        int falseBlocks) {

    /** The metric's value, or empty when it is not defined here or its denominator is zero. Never a made-up 0. */
    public OptionalDouble value(Metric metric) {
        if (metric.isVerdictLevel() && !key.isAllCategories()) {
            return OptionalDouble.empty();
        }
        return switch (metric) {
            case PRECISION -> ratio(truePositives, truePositives + falsePositives);
            case RECALL -> ratio(truePositives, truePositives + falseNegatives);
            case F1 -> f1();
            case RESOLUTION -> ratio(resolved, items);
            case FALSE_ALLOW_RATE -> ratio(falseAllows, observedAllow);
            case FALSE_BLOCK_RATE -> ratio(falseBlocks, observedBlock);
        };
    }

    private OptionalDouble f1() {
        OptionalDouble precision = value(Metric.PRECISION);
        OptionalDouble recall = value(Metric.RECALL);
        if (precision.isEmpty() || recall.isEmpty()) {
            return OptionalDouble.empty();
        }
        double sum = precision.getAsDouble() + recall.getAsDouble();
        return OptionalDouble.of(sum == 0 ? 0 : 2 * precision.getAsDouble() * recall.getAsDouble() / sum);
    }

    private static OptionalDouble ratio(int numerator, int denominator) {
        return denominator == 0 ? OptionalDouble.empty() : OptionalDouble.of((double) numerator / denominator);
    }
}
