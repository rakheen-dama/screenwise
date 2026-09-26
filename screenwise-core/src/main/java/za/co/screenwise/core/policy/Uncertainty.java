package za.co.screenwise.core.policy;

import za.co.screenwise.core.engine.Checks;

/**
 * Rule 5's parameters (docs/design/09-policy-profiles.md): the input goes to REVIEW when benign
 * coverage is below {@code minimumCoverage} and no model is confident. A model is confident when its
 * {@linkplain #certainty certainty} reaches {@code modelConfidence}, whichever way it leans: a model
 * sure that the text is clean counts as much as one sure that it is not.
 *
 * @param minimumCoverage the share of known words below which the input is uncertain, in [0, 1]
 * @param modelConfidence the certainty at which a model counts as confident, in [0, 1]
 */
public record Uncertainty(double minimumCoverage, double modelConfidence) {

    /**
     * Validates the components.
     *
     * @throws IllegalArgumentException if a component is outside [0, 1] or NaN
     */
    public Uncertainty {
        minimumCoverage = Checks.unitInterval(minimumCoverage, "minimumCoverage");
        modelConfidence = Checks.unitInterval(modelConfidence, "modelConfidence");
    }

    /** How far a calibrated score is from an even guess: {@code max(score, 1 - score)}. */
    public static double certainty(double score) {
        return Math.max(score, 1.0 - score);
    }

    /** Whether a model signal with {@code score} counts as confident under this rule. */
    public boolean isConfident(double score) {
        return certainty(score) >= modelConfidence;
    }
}
