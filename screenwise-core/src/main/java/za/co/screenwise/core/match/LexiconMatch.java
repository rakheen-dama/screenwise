package za.co.screenwise.core.match;

import java.util.Objects;
import za.co.screenwise.core.data.LexiconEntry;
import za.co.screenwise.core.engine.Checks;
import za.co.screenwise.core.engine.EvidenceRef;
import za.co.screenwise.core.engine.Signal;
import za.co.screenwise.core.engine.SignalSource;

/**
 * One occurrence of a lexicon entry in the input. {@link #toString()} shows the entry id, span and
 * score only.
 *
 * @param entry the entry that matched
 * @param start first original code point of the occurrence
 * @param end original code point just past the occurrence
 * @param score 1.0 when the primary candidate contains it, {@link LexiconMatcher#DERIVED_SCORE}
 *     when only derived candidates do
 */
public record LexiconMatch(LexiconEntry entry, int start, int end, double score) {

    /**
     * @throws IllegalArgumentException if the span is negative or empty, or the score is outside [0, 1]
     */
    public LexiconMatch {
        Objects.requireNonNull(entry, "entry");
        if (start < 0 || end <= start) {
            throw new IllegalArgumentException("span must satisfy 0 <= start < end");
        }
        score = Checks.unitInterval(score, "score");
    }

    /**
     * The occurrence as evidence for the policy: category, target group and severity from the entry,
     * this match's score, and the entry id with the span as evidence.
     */
    public Signal toSignal() {
        return new Signal(
                SignalSource.LEXICON,
                entry.category(),
                entry.targetGroup(),
                entry.severity(),
                score,
                new EvidenceRef(entry.id(), start, end));
    }
}
