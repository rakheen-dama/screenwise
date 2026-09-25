package za.co.screenwise.core.policy;

import java.util.EnumSet;
import java.util.List;
import java.util.Objects;
import za.co.screenwise.core.engine.ReasonCode;
import za.co.screenwise.core.engine.Signal;
import za.co.screenwise.core.engine.SignalSource;
import za.co.screenwise.core.engine.Verdict;
import za.co.screenwise.core.taxonomy.Severity;

/**
 * Versioned configuration that turns signals into a verdict (docs/design/09-policy-profiles.md).
 * Rules are evaluated in order; the strictest verdict wins, and every rule that reached that verdict
 * adds its reason code. Immutable; {@link #decide} is pure.
 *
 * <p>Rules in force:
 *
 * <ol>
 *   <li>A restricted-name signal blocks ({@link ReasonCode#RESTRICTED_NAME}).
 *   <li>A SEVERE lexicon signal, exact or fuzzy, blocks ({@link ReasonCode#LEXICON_SEVERE}).
 *   <li>Past decisions: not yet.
 *   <li>A fixed stand-in for the default profile's category thresholds: a HIGH lexicon signal blocks
 *       ({@link ReasonCode#CATEGORY_THRESHOLD}).
 *   <li>Coverage below {@code minimumCoverage} reviews ({@link ReasonCode#UNCERTAIN}); there is no
 *       model yet, so none is ever confident.
 * </ol>
 *
 * <p>Confidence is 1.0 for a block, since every blocking rule here is deterministic, and the
 * coverage ratio otherwise.
 *
 * @param name how requests refer to the profile, never blank
 * @param version from 1; recorded with every decision
 * @param minimumCoverage rule 5 reviews below this share of known words, in [0, 1]
 */
// SKELETON: completed by T-025 (profiles as data, per-category thresholds, rules 3 and 4, confidence)
public record PolicyProfile(String name, long version, double minimumCoverage) {

    /** The built-in profile requests name as {@code default}; coverage 0.6 is a placeholder to tune. */
    public static PolicyProfile defaultProfile() {
        return new PolicyProfile("default", 1, 0.6);
    }

    /**
     * Validates the components.
     *
     * @throws IllegalArgumentException if the name is blank, the version below 1 or the coverage
     *     outside [0, 1]
     */
    public PolicyProfile {
        Objects.requireNonNull(name, "name");
        if (name.isBlank()) {
            throw new IllegalArgumentException("name must not be blank");
        }
        if (version < 1) {
            throw new IllegalArgumentException("version must be at least 1");
        }
        if (!(minimumCoverage >= 0.0 && minimumCoverage <= 1.0)) {
            throw new IllegalArgumentException("minimumCoverage must be in [0, 1]");
        }
    }

    /** Decides {@code input}. */
    public PolicyDecision decide(PolicyInput input) {
        EnumSet<ReasonCode> block = EnumSet.noneOf(ReasonCode.class);
        for (Signal signal : input.signals()) {
            if (signal.source() == SignalSource.RESTRICTED_NAME) {
                block.add(ReasonCode.RESTRICTED_NAME);
            } else if (isLexicon(signal) && signal.severity() == Severity.SEVERE) {
                block.add(ReasonCode.LEXICON_SEVERE);
            } else if (isLexicon(signal) && signal.severity() == Severity.HIGH) {
                block.add(ReasonCode.CATEGORY_THRESHOLD);
            }
        }
        if (!block.isEmpty()) {
            return new PolicyDecision(Verdict.BLOCK, 1.0, List.copyOf(block));
        }
        double coverage = input.coverage().ratio();
        if (coverage < minimumCoverage) {
            return new PolicyDecision(Verdict.REVIEW, coverage, List.of(ReasonCode.UNCERTAIN));
        }
        return new PolicyDecision(Verdict.ALLOW, coverage, List.of());
    }

    private static boolean isLexicon(Signal signal) {
        return signal.source() == SignalSource.LEXICON || signal.source() == SignalSource.LEXICON_FUZZY;
    }
}
