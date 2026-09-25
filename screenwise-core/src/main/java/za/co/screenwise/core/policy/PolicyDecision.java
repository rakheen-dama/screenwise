package za.co.screenwise.core.policy;

import java.util.EnumSet;
import java.util.List;
import java.util.Objects;
import za.co.screenwise.core.engine.ReasonCode;
import za.co.screenwise.core.engine.Verdict;

/**
 * What a policy profile decided.
 *
 * @param verdict the verdict
 * @param confidence how sure the profile is, in [0, 1]
 * @param reasonCodes the rules that produced the verdict, once each in rule order; never empty for
 *     BLOCK or REVIEW
 */
public record PolicyDecision(Verdict verdict, double confidence, List<ReasonCode> reasonCodes) {

    /**
     * Validates the components.
     *
     * @throws IllegalArgumentException if confidence is outside [0, 1] or a BLOCK or REVIEW has no reason code
     */
    public PolicyDecision {
        Objects.requireNonNull(verdict, "verdict");
        if (!(confidence >= 0.0 && confidence <= 1.0)) {
            throw new IllegalArgumentException("confidence must be in [0, 1]");
        }
        var distinct = EnumSet.noneOf(ReasonCode.class);
        distinct.addAll(reasonCodes);
        reasonCodes = List.copyOf(distinct);
        if (verdict != Verdict.ALLOW && reasonCodes.isEmpty()) {
            throw new IllegalArgumentException(verdict + " requires at least one reason code");
        }
    }
}
