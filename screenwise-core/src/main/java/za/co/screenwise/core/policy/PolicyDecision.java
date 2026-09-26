package za.co.screenwise.core.policy;

import java.util.EnumSet;
import java.util.List;
import java.util.Objects;
import za.co.screenwise.core.engine.Checks;
import za.co.screenwise.core.engine.EvidenceRef;
import za.co.screenwise.core.engine.ReasonCode;
import za.co.screenwise.core.engine.Verdict;

/**
 * What a policy profile decided.
 *
 * @param verdict the verdict
 * @param confidence how sure the profile is, in [0, 1], as docs/design/09-policy-profiles.md
 *     defines it; {@code -0.0} is stored as {@code 0.0}
 * @param reasonCodes the rules that produced the verdict, once each in rule order; never empty for
 *     BLOCK or REVIEW
 * @param claimedRestrictedNames restricted-name hits rule 1 skipped because a verified-owner claim
 *     covered them; the skip is part of the evidence. Copied
 */
public record PolicyDecision(
        Verdict verdict, double confidence, List<ReasonCode> reasonCodes, List<EvidenceRef> claimedRestrictedNames) {

    /**
     * Validates the components.
     *
     * @throws IllegalArgumentException if confidence is outside [0, 1] or NaN, or a BLOCK or REVIEW
     *     has no reason code
     */
    public PolicyDecision {
        Objects.requireNonNull(verdict, "verdict");
        confidence = Checks.unitInterval(confidence, "confidence");
        // Declaration order of ReasonCode is rule order, so an EnumSet sorts and deduplicates in one step.
        var distinct = EnumSet.noneOf(ReasonCode.class);
        distinct.addAll(Objects.requireNonNull(reasonCodes, "reasonCodes"));
        reasonCodes = List.copyOf(distinct);
        claimedRestrictedNames = List.copyOf(Objects.requireNonNull(claimedRestrictedNames, "claimedRestrictedNames"));
        if (verdict != Verdict.ALLOW && reasonCodes.isEmpty()) {
            throw new IllegalArgumentException(verdict + " requires at least one reason code");
        }
    }

    /** A decision that skipped no restricted name. */
    public PolicyDecision(Verdict verdict, double confidence, List<ReasonCode> reasonCodes) {
        this(verdict, confidence, reasonCodes, List.of());
    }
}
