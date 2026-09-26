package za.co.screenwise.core.archfixture.stages.match;

import za.co.screenwise.core.engine.Verdict;

/** A stage that decides: breaks the signals-not-verdicts rule (ADR 0002) on purpose. */
public final class ReturnsVerdict {

    private ReturnsVerdict() {}

    public static Verdict decide(String text) {
        return text.isEmpty() ? Verdict.REVIEW : Verdict.ALLOW;
    }
}
