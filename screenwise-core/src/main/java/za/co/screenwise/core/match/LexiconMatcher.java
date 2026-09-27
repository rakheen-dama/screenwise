package za.co.screenwise.core.match;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import org.jspecify.annotations.Nullable;
import za.co.screenwise.core.data.EntryStatus;
import za.co.screenwise.core.data.LexiconEntry;
import za.co.screenwise.core.data.MatchMode;
import za.co.screenwise.core.normalise.NormalisedText;
import za.co.screenwise.core.normalise.Normaliser;
import za.co.screenwise.core.normalise.Step;
import za.co.screenwise.core.normalise.Words;

/**
 * Finds lexicon terms and their variants in the normalised candidates of one input, by each
 * entry's {@link MatchMode}, and cancels the hits its allow-phrases cover (docs/design/04-tier1-pipeline.md,
 * section 5.2). Terms and phrases go through the same {@link Normaliser} as input (its primary
 * candidate), so they compare like for like. Built once per snapshot; immutable and thread-safe.
 */
// SKELETON: completed by T-022 (bounded edit-distance matching)
public final class LexiconMatcher {

    /**
     * The score of an occurrence found only in derived candidates. A derived candidate is a reading
     * of the text, not the text, and readings produce accidental hits; this sits above every block
     * threshold of the built-in profiles so no verdict changes, and lets a profile tell the two apart.
     * A placeholder until the golden set (H-005) tunes it; fuzzy hits (T-022) score below it.
     */
    public static final double DERIVED_SCORE = 0.9;

    private static final double PRIMARY_SCORE = 1.0;

    private static final Comparator<Hit> BY_ENTRY_THEN_START =
            Comparator.comparingInt(Hit::entry).thenComparingInt(Hit::start);

    private static final Comparator<LexiconMatch> BY_SPAN_THEN_ID = Comparator.comparingInt(LexiconMatch::start)
            .thenComparingInt(LexiconMatch::end)
            .thenComparing(match -> match.entry().id());

    private final AhoCorasick automaton;
    private final LexiconEntry[] entries;
    private final int[] entryOfPattern;
    private final boolean[] isPhrase;

    private LexiconMatcher(AhoCorasick automaton, LexiconEntry[] entries, int[] entryOfPattern, boolean[] isPhrase) {
        this.automaton = automaton;
        this.entries = entries;
        this.entryOfPattern = entryOfPattern;
        this.isPhrase = isPhrase;
    }

    /**
     * Indexes the {@link EntryStatus#ACTIVE} entries; others are left out. Each allow-phrase is
     * indexed in its primary form and with its separators removed, so that a phrase run together, or
     * split by separators the joined candidate removes, is recognised; a phrase of three or more
     * words joined in only some places is not (design section 5.2).
     */
    public static LexiconMatcher build(List<LexiconEntry> entries, Normaliser normaliser) {
        // Build-time structures may box; matching never touches them.
        List<LexiconEntry> active = new ArrayList<>();
        List<int[]> patterns = new ArrayList<>();
        List<Integer> owners = new ArrayList<>();
        List<Boolean> phrases = new ArrayList<>();
        for (LexiconEntry entry : entries) {
            if (entry.status() != EntryStatus.ACTIVE) {
                continue;
            }
            int index = active.size();
            active.add(entry);
            List<String> spellings = new ArrayList<>(entry.variants());
            spellings.addFirst(entry.term());
            for (String spelling : spellings) {
                patterns.add(Patterns.of(spelling, normaliser));
                owners.add(index);
                phrases.add(false);
            }
            for (String phrase : entry.allowPhrases()) {
                int[] primary = Patterns.of(phrase, normaliser);
                int[] flat = Patterns.flat(phrase, normaliser);
                patterns.add(primary);
                owners.add(index);
                phrases.add(true);
                if (flat.length > 0 && flat.length != primary.length) {
                    patterns.add(flat);
                    owners.add(index);
                    phrases.add(true);
                }
            }
        }
        boolean[] isPhrase = new boolean[phrases.size()];
        for (int i = 0; i < isPhrase.length; i++) {
            isPhrase[i] = phrases.get(i);
        }
        return new LexiconMatcher(
                AhoCorasick.build(patterns),
                active.toArray(LexiconEntry[]::new),
                owners.stream().mapToInt(Integer::intValue).toArray(),
                isPhrase);
    }

    /**
     * Every occurrence of every entry in the candidates of one input, ordered by span. An occurrence
     * is reported once however many candidates, spellings or overlapping hits found it: hits of one
     * entry whose original spans overlap merge into the span covering them all. It scores 1.0 when
     * the primary candidate contains it, {@link #DERIVED_SCORE} otherwise. A hit inside an occurrence
     * of one of its own entry's allow-phrases, found in any candidate, is cancelled.
     *
     * <p>Match modes bind on the candidate: {@code WHOLE_WORD} is a whole word, {@code PREFIX} starts
     * a word, {@code STEM} and {@code ANYWHERE} may sit inside one. The flat candidate ({@link
     * Step#FLAT}) runs the whole input together, so there only {@code ANYWHERE} may straddle words;
     * any other hit must cover every word of it, a term spaced out as the whole input. Allow-phrases
     * bind with their entry's mode.
     *
     * @param candidates the normaliser's candidates for one input, primary first
     * @throws IllegalArgumentException if there is no candidate or the first is not the primary
     */
    public List<LexiconMatch> match(List<NormalisedText> candidates) {
        if (candidates.isEmpty() || !candidates.getFirst().isPrimary()) {
            throw new IllegalArgumentException("the first candidate must be the primary one");
        }
        List<Hit> hits = new ArrayList<>();
        List<Hit> phrases = new ArrayList<>();
        for (NormalisedText candidate : candidates) {
            double score = candidate.isPrimary() ? PRIMARY_SCORE : DERIVED_SCORE;
            boolean flat = candidate.derivedBy(Step.FLAT);
            automaton.search(candidate, (pattern, start, end) -> {
                int entry = entryOfPattern[pattern];
                if (binds(entries[entry].matchMode(), flat, candidate, start, end)) {
                    Hit hit = new Hit(entry, candidate.originalStart(start), candidate.originalEnd(end - 1), score);
                    (isPhrase[pattern] ? phrases : hits).add(hit);
                }
            });
        }
        return hits.isEmpty() ? List.of() : occurrences(hits, phrases);
    }

    private static boolean binds(MatchMode mode, boolean flat, NormalisedText text, int start, int end) {
        if (flat && mode != MatchMode.ANYWHERE) {
            // O(length) per hit; hits are rare.
            return Words.noWordsOutside(text, start, end);
        }
        return switch (mode) {
            case WHOLE_WORD -> Words.isWholeWord(text, start, end);
            // Up to the end of the text the right-hand boundary holds by definition, so this asks
            // only whether the hit starts a word.
            case PREFIX -> Words.isWholeWord(text, start, text.length());
            case STEM, ANYWHERE -> true;
        };
    }

    private List<LexiconMatch> occurrences(List<Hit> hits, List<Hit> phrases) {
        hits.sort(BY_ENTRY_THEN_START);
        List<LexiconMatch> matches = new ArrayList<>();
        @Nullable Hit current = null;
        for (Hit hit : hits) {
            if (coveredByPhrase(hit, phrases)) {
                continue;
            }
            if (current != null && hit.entry() == current.entry() && hit.start() < current.end()) {
                current = new Hit(
                        current.entry(),
                        current.start(),
                        Math.max(current.end(), hit.end()),
                        Math.max(current.score(), hit.score()));
            } else {
                if (current != null) {
                    matches.add(toMatch(current));
                }
                current = hit;
            }
        }
        if (current != null) {
            matches.add(toMatch(current));
        }
        matches.sort(BY_SPAN_THEN_ID);
        return matches;
    }

    private static boolean coveredByPhrase(Hit hit, List<Hit> phrases) {
        for (Hit phrase : phrases) {
            if (phrase.entry() == hit.entry() && phrase.start() <= hit.start() && hit.end() <= phrase.end()) {
                return true;
            }
        }
        return false;
    }

    private LexiconMatch toMatch(Hit hit) {
        return new LexiconMatch(entries[hit.entry()], hit.start(), hit.end(), hit.score());
    }

    /** One hit of a term or phrase in original code points, before phrases and overlaps are resolved. */
    private record Hit(int entry, int start, int end, double score) {}
}
