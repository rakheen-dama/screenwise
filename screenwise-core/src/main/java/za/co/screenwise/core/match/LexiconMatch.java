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
 *     when only derived candidates do, {@link LexiconMatcher#FUZZY_SCORE} when it was found only
 *     within the entry's edit distance
 * @param distance 0 for an exact occurrence; otherwise the fewest edits of any fuzzy hit in it
 */
public record LexiconMatch(LexiconEntry entry, int start, int end, double score, int distance) {

    /**
     * @throws IllegalArgumentException if the span is negative or empty, the score is outside [0, 1]
     *     or the distance is negative
     */
    public LexiconMatch {
        Objects.requireNonNull(entry, "entry");
        if (start < 0 || end <= start) {
            throw new IllegalArgumentException("span must satisfy 0 <= start < end");
        }
        score = Checks.unitInterval(score, "score");
        if (distance < 0) {
            throw new IllegalArgumentException("distance must not be negative");
        }
    }

    /** An exact occurrence. */
    public LexiconMatch(LexiconEntry entry, int start, int end, double score) {
        this(entry, start, end, score, 0);
    }

    /**
     * The occurrence as evidence for the policy: category, target group and severity from the entry,
     * this match's score, and the entry id with the span as evidence. An exact occurrence is a {@link
     * SignalSource#LEXICON} signal; a fuzzy one is {@link SignalSource#LEXICON_FUZZY} with its
     * distance in the evidence.
     */
    public Signal toSignal() {
        return new Signal(
                distance == 0 ? SignalSource.LEXICON : SignalSource.LEXICON_FUZZY,
                entry.category(),
                entry.targetGroup(),
                entry.severity(),
                score,
                distance == 0
                        ? new EvidenceRef(entry.id(), start, end)
                        : new EvidenceRef(entry.id(), start, end, distance));
    }
}
