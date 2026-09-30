package za.co.screenwise.core.vocabimport;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Token counts over a corpus, and the common words a {@link Cutoff} selects from them. We count the
 * tokens ourselves from the corpus text (SOURCES.md: derive our own lists), with the engine's token
 * rule, so a word is counted the way input will be read.
 */
final class FrequencyList {

    /**
     * Which tokens count as common words: seen at least {@code minCount} times, and at most the
     * {@code maxTokens} most frequent of those (ties broken by the token, so the choice is stable).
     */
    record Cutoff(int minCount, int maxTokens) {

        Cutoff {
            if (minCount < 1 || maxTokens < 1) {
                throw new IllegalArgumentException("a cut-off needs a positive count and size");
            }
        }

        /** The header note that documents this cut-off and what it was applied to. */
        String describe(FrequencyList counted) {
            return "cut-off: tokens seen at least " + minCount + " times, at most the " + maxTokens + " most frequent; "
                    + counted.total() + " tokens counted, " + counted.distinct() + " distinct";
        }
    }

    private final Map<String, int[]> counts = new HashMap<>();
    private long total;

    /** Counts every token of {@code text}. */
    void add(String text) {
        TokenExtractor.tokens(text, token -> {
            counts.computeIfAbsent(token, key -> new int[1])[0]++;
            total++;
        });
    }

    long total() {
        return total;
    }

    int distinct() {
        return counts.size();
    }

    /** The tokens the cut-off keeps, in no particular order (the file sorts them). */
    List<String> select(Cutoff cutoff) {
        List<Map.Entry<String, int[]>> frequent = new ArrayList<>();
        for (Map.Entry<String, int[]> entry : counts.entrySet()) {
            if (entry.getValue()[0] >= cutoff.minCount()) {
                frequent.add(entry);
            }
        }
        frequent.sort(Comparator.comparingInt((Map.Entry<String, int[]> entry) -> -entry.getValue()[0])
                .thenComparing(Map.Entry::getKey));
        List<String> selected = new ArrayList<>();
        for (int i = 0; i < Math.min(cutoff.maxTokens(), frequent.size()); i++) {
            selected.add(frequent.get(i).getKey());
        }
        return selected;
    }
}
