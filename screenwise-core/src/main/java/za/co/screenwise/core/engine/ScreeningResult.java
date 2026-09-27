package za.co.screenwise.core.engine;

import java.util.EnumSet;
import java.util.List;
import java.util.Objects;

/**
 * The engine's answer to one {@link ScreeningRequest}: the verdict, the signals behind it and the
 * versions that produced it. Lists are copied on construction and unmodifiable.
 *
 * @param verdict what the policy profile decided
 * @param confidence how sure the policy is of the verdict, in [0, 1], as docs/design/09-policy-profiles.md
 *     ("Confidence") and {@link za.co.screenwise.core.policy.PolicyProfile} define it; {@code -0.0} is
 *     stored as {@code 0.0}
 * @param signals every signal the engine produced, in any order
 * @param reasonCodes why; stored once each in rule order whatever order they arrive in, so clients
 *     see a stable list. Never empty for {@link Verdict#BLOCK} or {@link Verdict#REVIEW}; may be
 *     non-empty for {@link Verdict#ALLOW}
 * @param versions lexicon, model and policy versions that produced this result
 * @param normalisedText the primary normalised candidate the engine screened; stored with the
 *     decision and used as the decision-cache key. It is screened text, so {@link #toString()}
 *     leaves it out.
 * @param claimedRestrictedNames the restricted-name hits the policy skipped because of a verified-owner
 *     claim the profile permits; each is still among {@code signals}. Empty when nothing was claimed
 */
public record ScreeningResult(
        Verdict verdict,
        double confidence,
        List<Signal> signals,
        List<ReasonCode> reasonCodes,
        Versions versions,
        String normalisedText,
        List<EvidenceRef> claimedRestrictedNames) {

    /**
     * Validates the components.
     *
     * @throws NullPointerException if any component or list element is null
     * @throws IllegalArgumentException if confidence is outside [0, 1] or NaN, or a BLOCK or REVIEW
     *     has no reason code
     */
    public ScreeningResult {
        Objects.requireNonNull(verdict, "verdict");
        confidence = Checks.unitInterval(confidence, "confidence");
        signals = List.copyOf(Objects.requireNonNull(signals, "signals"));
        // Declaration order of ReasonCode is rule order, so an EnumSet sorts and deduplicates in one step.
        var distinct = EnumSet.noneOf(ReasonCode.class);
        distinct.addAll(Objects.requireNonNull(reasonCodes, "reasonCodes"));
        reasonCodes = List.copyOf(distinct);
        Objects.requireNonNull(versions, "versions");
        Objects.requireNonNull(normalisedText, "normalisedText");
        claimedRestrictedNames = List.copyOf(Objects.requireNonNull(claimedRestrictedNames, "claimedRestrictedNames"));
        if (verdict != Verdict.ALLOW && reasonCodes.isEmpty()) {
            throw new IllegalArgumentException(verdict + " requires at least one reason code");
        }
    }

    /** A result in which nothing was claimed. */
    public ScreeningResult(
            Verdict verdict,
            double confidence,
            List<Signal> signals,
            List<ReasonCode> reasonCodes,
            Versions versions,
            String normalisedText) {
        this(verdict, confidence, signals, reasonCodes, versions, normalisedText, List.of());
    }

    @Override
    public String toString() {
        return "ScreeningResult[verdict=" + verdict + ", confidence=" + confidence + ", signals=" + signals
                + ", reasonCodes=" + reasonCodes + ", versions=" + versions + ", normalisedText=<"
                + normalisedText.codePointCount(0, normalisedText.length()) + " code points>, claimedRestrictedNames="
                + claimedRestrictedNames + "]";
    }
}
