package za.co.screenwise.core.match;

import za.co.screenwise.core.data.LexiconEntry;
import za.co.screenwise.core.engine.EvidenceRef;
import za.co.screenwise.core.engine.Signal;
import za.co.screenwise.core.engine.SignalSource;

/**
 * One lexicon hit. {@link #toString()} shows the entry id and span only.
 *
 * @param entry the entry that matched
 * @param start first original code point of the hit
 * @param end original code point just past the hit
 */
public record LexiconMatch(LexiconEntry entry, int start, int end) {

    /**
     * The hit as evidence for the policy: category, target group and severity from the entry, score
     * 1.0. A hit on a substituted candidate (digits read as letters) scores the same for now.
     */
    // SKELETON: completed by T-021 (the span joins the evidence; dedupe on entry and span; score per candidate)
    public Signal toSignal() {
        return new Signal(
                SignalSource.LEXICON,
                entry.category(),
                entry.targetGroup(),
                entry.severity(),
                1.0,
                new EvidenceRef(entry.id()));
    }
}
