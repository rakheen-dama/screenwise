package za.co.screenwise.core.engine;

import java.util.List;
import java.util.Objects;

/**
 * The engine's answer to one {@link ScreeningRequest}: the verdict, the signals behind it and the
 * versions that produced it. Lists are copied on construction and unmodifiable.
 *
 * @param verdict what the policy profile decided
 * @param confidence how sure the policy is of the verdict, in [0, 1]; {@code -0.0} is stored as
 *     {@code 0.0}. Its exact definition belongs to the policy engine (T-025).
 * @param signals every signal the engine produced, in any order
 * @param reasonCodes why, in rule order; never empty for {@link Verdict#BLOCK} or {@link
 *     Verdict#REVIEW}, and may be non-empty for {@link Verdict#ALLOW}
 * @param versions lexicon, model and policy versions that produced this result
 * @throws NullPointerException if any component or list element is null
 * @throws IllegalArgumentException if confidence is outside [0, 1] or NaN, or a BLOCK or REVIEW
 *     has no reason code
 */
public record ScreeningResult(
        Verdict verdict, double confidence, List<Signal> signals, List<ReasonCode> reasonCodes, Versions versions) {

    public ScreeningResult {
        Objects.requireNonNull(verdict, "verdict");
        confidence = Checks.unitInterval(confidence, "confidence");
        signals = List.copyOf(Objects.requireNonNull(signals, "signals"));
        reasonCodes = List.copyOf(Objects.requireNonNull(reasonCodes, "reasonCodes"));
        Objects.requireNonNull(versions, "versions");
        if (verdict != Verdict.ALLOW && reasonCodes.isEmpty()) {
            throw new IllegalArgumentException(verdict + " requires at least one reason code");
        }
    }
}
