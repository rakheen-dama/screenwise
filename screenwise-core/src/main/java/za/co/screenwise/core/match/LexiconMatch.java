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
 * @param nearBenign a fuzzy occurrence of a {@linkplain LexiconEntry#isUniversal() universal} entry
 *     whose every hit lies on a word the benign vocabulary lists
 */
public record LexiconMatch(LexiconEntry entry, int start, int end, double score, int distance, boolean nearBenign) {

    /**
     * @throws IllegalArgumentException if the span is negative or empty, the score is outside [0, 1],
     *     the distance is negative, or an exact occurrence is marked near-benign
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
        if (nearBenign && distance == 0) {
            throw new IllegalArgumentException("only a fuzzy occurrence can be near a benign word");
        }
    }

    /** An occurrence that is not near a benign word. */
    public LexiconMatch(LexiconEntry entry, int start, int end, double score, int distance) {
        this(entry, start, end, score, distance, false);
    }

    /** An exact occurrence. */
    public LexiconMatch(LexiconEntry entry, int start, int end, double score) {
        this(entry, start, end, score, 0, false);
    }

    /**
     * The occurrence as evidence for the policy: category, target group and severity from the entry,
     * this match's score, and the entry id with the span as evidence. An exact occurrence is a {@link
     * SignalSource#LEXICON} signal; a fuzzy one is {@link SignalSource#LEXICON_FUZZY}, or {@link
     * SignalSource#LEXICON_FUZZY_BENIGN} when near a benign word, with its distance in the evidence.
     */
    public Signal toSignal() {
        return new Signal(
                distance == 0
                        ? SignalSource.LEXICON
                        : nearBenign ? SignalSource.LEXICON_FUZZY_BENIGN : SignalSource.LEXICON_FUZZY,
                entry.category(),
                entry.targetGroup(),
                entry.severity(),
                score,
                distance == 0
                        ? new EvidenceRef(entry.id(), start, end)
                        : new EvidenceRef(entry.id(), start, end, distance));
    }
}
