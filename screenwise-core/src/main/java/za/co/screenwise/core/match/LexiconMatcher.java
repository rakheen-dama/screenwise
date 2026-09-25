package za.co.screenwise.core.match;

import java.util.ArrayList;
import java.util.List;
import za.co.screenwise.core.data.EntryStatus;
import za.co.screenwise.core.data.LexiconEntry;
import za.co.screenwise.core.normalise.NormalisedText;
import za.co.screenwise.core.normalise.Normaliser;
import za.co.screenwise.core.normalise.Words;

/**
 * Finds lexicon terms and their variants in a normalised candidate. Terms go through the same
 * {@link Normaliser} as input (its primary candidate), so they compare like for like. Built once per
 * snapshot; immutable and thread-safe.
 */
// SKELETON: completed by T-021 (match modes other than WHOLE_WORD, allow-phrases)
// SKELETON: completed by T-022 (bounded edit-distance matching)
public final class LexiconMatcher {

    private final AhoCorasick automaton;
    private final LexiconEntry[] entryOfPattern;

    private LexiconMatcher(AhoCorasick automaton, LexiconEntry[] entryOfPattern) {
        this.automaton = automaton;
        this.entryOfPattern = entryOfPattern;
    }

    /** Indexes the {@link EntryStatus#ACTIVE} entries; others are left out. */
    public static LexiconMatcher build(List<LexiconEntry> entries, Normaliser normaliser) {
        List<int[]> patterns = new ArrayList<>();
        List<LexiconEntry> owners = new ArrayList<>();
        for (LexiconEntry entry : entries) {
            if (entry.status() != EntryStatus.ACTIVE) {
                continue;
            }
            patterns.add(Patterns.of(entry.term(), normaliser));
            owners.add(entry);
            for (String variant : entry.variants()) {
                patterns.add(Patterns.of(variant, normaliser));
                owners.add(entry);
            }
        }
        return new LexiconMatcher(AhoCorasick.build(patterns), owners.toArray(LexiconEntry[]::new));
    }

    /**
     * Every whole-word occurrence of every term and variant in {@code text}. An entry found through
     * both its term and a variant, or found twice, is reported each time.
     */
    public List<LexiconMatch> match(NormalisedText text) {
        List<LexiconMatch> matches = new ArrayList<>();
        automaton.search(text, (pattern, start, end) -> {
            if (Words.isWholeWord(text, start, end)) {
                matches.add(new LexiconMatch(
                        entryOfPattern[pattern], text.originalStart(start), text.originalEnd(end - 1)));
            }
        });
        return matches;
    }
}
