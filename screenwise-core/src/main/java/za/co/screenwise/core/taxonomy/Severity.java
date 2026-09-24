package za.co.screenwise.core.taxonomy;

/**
 * How serious a finding is. Ordered from least to most serious; the order is part of the contract.
 *
 * <p>See docs/design/07-taxonomy.md, section 8.3.
 */
public enum Severity {
    NONE,
    LOW,
    MEDIUM,
    HIGH,
    SEVERE;

    /** Returns true when this severity is the same as or more serious than {@code other}. */
    public boolean isAtLeast(Severity other) {
        return compareTo(other) >= 0;
    }
}
