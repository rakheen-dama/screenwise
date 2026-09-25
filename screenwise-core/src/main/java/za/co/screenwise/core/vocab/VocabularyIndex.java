package za.co.screenwise.core.vocab;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import za.co.screenwise.core.data.BenignVocabulary;
import za.co.screenwise.core.normalise.NormalisedText;
import za.co.screenwise.core.normalise.Normaliser;
import za.co.screenwise.core.normalise.Words;

/**
 * Every benign token from every vocabulary file, normalised like input, in one set. Built once per
 * snapshot; immutable and thread-safe.
 */
// SKELETON: completed by T-024 (compact structure, per-token kinds, lookup without allocation)
public final class VocabularyIndex {

    private final Set<String> tokens;

    private VocabularyIndex(Set<String> tokens) {
        this.tokens = tokens;
    }

    /** Indexes the tokens of every file, through the primary candidate of {@code normaliser}. */
    public static VocabularyIndex build(List<BenignVocabulary> vocabularies, Normaliser normaliser) {
        Set<String> tokens = new HashSet<>();
        for (BenignVocabulary vocabulary : vocabularies) {
            for (String token : vocabulary.tokens()) {
                tokens.add(normaliser.normalise(token).getFirst().text());
            }
        }
        return new VocabularyIndex(Set.copyOf(tokens));
    }

    /** Coverage of {@code text}, which should be the primary candidate. */
    public Coverage coverage(NormalisedText text) {
        int[] counts = new int[2];
        String candidate = text.text();
        Words.forEach(text, (start, end) -> {
            counts[0]++;
            int from = candidate.offsetByCodePoints(0, start);
            int to = candidate.offsetByCodePoints(from, end - start);
            if (tokens.contains(candidate.substring(from, to))) {
                counts[1]++;
            }
        });
        return new Coverage(counts[0], counts[1]);
    }
}
