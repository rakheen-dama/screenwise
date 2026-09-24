package za.co.screenwise.core.testsupport.goldenset;

import java.util.Optional;

/**
 * What the harness measures. Category metrics are defined on category rows and on the ALL row
 * (micro-averaged); verdict metrics only on the ALL row, because a verdict belongs to an item, not
 * to one of its categories. See data/golden-set/README.md for the definitions.
 */
public enum Metric {
    PRECISION("precision", false),
    RECALL("recall", false),
    F1("f1", false),
    /** Share of items the first call settled: not REVIEW. */
    RESOLUTION("resolution", true),
    /** Of the items answered ALLOW, the share that should not have been. */
    FALSE_ALLOW_RATE("falseAllowRate", true),
    /** Of the items answered BLOCK, the share that should not have been. */
    FALSE_BLOCK_RATE("falseBlockRate", true);

    private final String jsonName;
    private final boolean verdictLevel;

    Metric(String jsonName, boolean verdictLevel) {
        this.jsonName = jsonName;
        this.verdictLevel = verdictLevel;
    }

    /** The name used in baseline.json and the reports. */
    public String jsonName() {
        return jsonName;
    }

    /** Returns true for metrics defined only on the ALL row. */
    public boolean isVerdictLevel() {
        return verdictLevel;
    }

    static Optional<Metric> fromJsonName(String name) {
        for (Metric metric : values()) {
            if (metric.jsonName.equals(name)) {
                return Optional.of(metric);
            }
        }
        return Optional.empty();
    }
}
