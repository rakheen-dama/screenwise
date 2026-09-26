package za.co.screenwise.core.policy;

import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;
import za.co.screenwise.core.taxonomy.Severity;

/**
 * A category's thresholds by severity. Every severity but {@link Severity#NONE} has thresholds, so a
 * profile that forgets one fails to build rather than silently passing; NONE marks a checked but
 * clean category, which never decides.
 *
 * @param bySeverity thresholds for LOW, MEDIUM, HIGH and SEVERE; copied
 */
public record SeverityThresholds(Map<Severity, Thresholds> bySeverity) {

    /**
     * Validates the components.
     *
     * @throws IllegalArgumentException if a severity other than NONE has no thresholds, or NONE has
     *     some
     */
    public SeverityThresholds {
        Objects.requireNonNull(bySeverity, "bySeverity");
        if (bySeverity.containsKey(Severity.NONE)) {
            throw new IllegalArgumentException("severity NONE takes no thresholds");
        }
        for (Severity severity : Severity.values()) {
            if (severity != Severity.NONE && bySeverity.get(severity) == null) {
                throw new IllegalArgumentException("thresholds for severity " + severity + " are missing");
            }
        }
        // An EnumMap makes the hot-path lookup an array read; the view keeps the record immutable.
        bySeverity = Collections.unmodifiableMap(new EnumMap<>(bySeverity));
    }

    /** The same thresholds at every severity. */
    public static SeverityThresholds all(Thresholds thresholds) {
        return from(Severity.LOW, thresholds);
    }

    /** {@code thresholds} at {@code floor} and above; {@link Thresholds#PASS} below it. */
    public static SeverityThresholds from(Severity floor, Thresholds thresholds) {
        Map<Severity, Thresholds> map = new EnumMap<>(Severity.class);
        for (Severity severity : Severity.values()) {
            if (severity != Severity.NONE) {
                map.put(severity, severity.isAtLeast(floor) ? thresholds : Thresholds.PASS);
            }
        }
        return new SeverityThresholds(map);
    }

    /** Thresholds for each severity, least serious first. */
    public static SeverityThresholds of(Thresholds low, Thresholds medium, Thresholds high, Thresholds severe) {
        Map<Severity, Thresholds> map = new EnumMap<>(Severity.class);
        map.put(Severity.LOW, low);
        map.put(Severity.MEDIUM, medium);
        map.put(Severity.HIGH, high);
        map.put(Severity.SEVERE, severe);
        return new SeverityThresholds(map);
    }

    /** The thresholds at {@code severity}; {@link Thresholds#PASS} for NONE. */
    public Thresholds at(Severity severity) {
        Thresholds thresholds = bySeverity.get(severity);
        return thresholds == null ? Thresholds.PASS : thresholds;
    }
}
