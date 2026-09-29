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
import za.co.screenwise.core.vocab.VocabularyIndex;

/**
 * Finds lexicon terms and their variants in the normalised candidates of one input, by each
 * entry's {@link MatchMode}, exactly and, for entries with a fuzzy tolerance, within that edit
 * distance; and cancels the hits its allow-phrases cover (docs/design/04-tier1-pipeline.md, section
 * 5.2). Terms and phrases go through the same {@link Normaliser} as input (its primary candidate
 * and its diacritics step), so they compare like for like. Built once per snapshot; immutable and thread-safe.
 */
public final class LexiconMatcher {

    /**
     * The score of an occurrence found only in derived candidates. A derived candidate is a reading
     * of the text, not the text, and readings produce accidental hits; this sits above every block
     * threshold of the built-in profiles so no verdict changes, and lets a profile tell the two apart.
     * A placeholder until the golden set (H-005) tunes it; fuzzy hits score below it.
     */
    public static final double DERIVED_SCORE = 0.9;

    /**
     * The score of an occurrence found only within an entry's edit distance, whatever the distance
     * and the candidate. Below {@link #DERIVED_SCORE}, so exact beats derived exact beats fuzzy, and
     * between the built-in profiles' HIGH review and block thresholds, so a fuzzy HIGH hit goes to
     * review while a fuzzy SEVERE hit still blocks by policy rule 2. A placeholder until the golden
     * set (H-005) tunes it.
     */
    public static final double FUZZY_SCORE = 0.75;

    private static final double PRIMARY_SCORE = 1.0;

    private static final Comparator<Hit> BY_ENTRY_THEN_START =
            Comparator.comparingInt(Hit::entry).thenComparingInt(Hit::start);

    private static final Comparator<LexiconMatch> BY_SPAN_THEN_ID = Comparator.comparingInt(LexiconMatch::start)
            .thenComparingInt(LexiconMatch::end)
            .thenComparing(match -> match.entry().id());

    private final AhoCorasick automaton;
    private final FuzzyIndex fuzzy;
    private final VocabularyIndex vocabulary;
    private final LexiconEntry[] entries;
    private final int[] entryOfPattern;
    private final boolean[] isPhrase;
    private final boolean[] isDerived;

    private LexiconMatcher(
            AhoCorasick automaton,
            FuzzyIndex fuzzy,
            VocabularyIndex vocabulary,
            LexiconEntry[] entries,
            int[] entryOfPattern,
            boolean[] isPhrase,
            boolean[] isDerived) {
        this.automaton = automaton;
        this.fuzzy = fuzzy;
        this.vocabulary = vocabulary;
        this.entries = entries;
        this.entryOfPattern = entryOfPattern;
        this.isPhrase = isPhrase;
        this.isDerived = isDerived;
    }

    /**
     * Indexes the {@link EntryStatus#ACTIVE} entries; others are left out. Each term, variant and
     * allow-phrase is indexed in its primary form and in its derived readings: run together, without
     * its marks (as {@link Normaliser#withoutMarks} drops them), and both. A spelling is therefore
     * recognised with or without its marks and spaces, and a phrase also when split by separators
     * the joined candidate removes; a phrase of three or more words joined in only some places is
     * not (design section 5.2).
     *
     * <p>Spellings of entries with a fuzzy tolerance are also indexed for bounded edit-distance
     * matching, under the loader's severity and length rule whatever the entries' source. {@code
     * vocabulary} guards those fuzzy hits: a benign word is not a near miss.
     *
     * <p>{@linkplain LexiconEntry#isUniversal() Universal} entries index no allow-phrases, so none
     * cancels them, whatever their source.
     *
     * @throws IllegalArgumentException naming the entry and the field, never the value, if a term,
     *     variant or allow-phrase of an ACTIVE entry normalises to nothing
     */
    public static LexiconMatcher build(List<LexiconEntry> entries, Normaliser normaliser, VocabularyIndex vocabulary) {
        // Build-time structures may box; matching never touches them.
        List<LexiconEntry> active = new ArrayList<>();
        List<int[]> patterns = new ArrayList<>();
        List<Integer> owners = new ArrayList<>();
        List<Boolean> phrases = new ArrayList<>();
        List<Boolean> derived = new ArrayList<>();
        for (LexiconEntry entry : entries) {
            if (entry.status() != EntryStatus.ACTIVE) {
                continue;
            }
            int index = active.size();
            active.add(entry);
            List<String> spellings = new ArrayList<>(entry.variants());
            spellings.addFirst(entry.term());
            for (int i = 0; i < spellings.size(); i++) {
                List<int[]> readings = Patterns.readings(spellings.get(i), normaliser);
                Patterns.nonEmpty(readings.getFirst(), entry.id(), i == 0 ? "term" : "variant " + i);
                for (int r = 0; r < readings.size(); r++) {
                    patterns.add(readings.get(r));
                    owners.add(index);
                    phrases.add(false);
                    derived.add(r > 0);
                }
            }
            List<String> allowPhrases = entry.isUniversal() ? List.of() : entry.allowPhrases();
            for (int i = 0; i < allowPhrases.size(); i++) {
                List<int[]> readings = Patterns.readings(allowPhrases.get(i), normaliser);
                Patterns.nonEmpty(readings.getFirst(), entry.id(), "allow-phrase " + (i + 1));
                for (int r = 0; r < readings.size(); r++) {
                    patterns.add(readings.get(r));
                    owners.add(index);
                    phrases.add(true);
                    derived.add(r > 0);
                }
            }
        }
        boolean[] isPhrase = new boolean[phrases.size()];
        boolean[] isDerived = new boolean[derived.size()];
        for (int i = 0; i < isPhrase.length; i++) {
            isPhrase[i] = phrases.get(i);
            isDerived[i] = derived.get(i);
        }
        return new LexiconMatcher(
                AhoCorasick.build(patterns),
                FuzzyIndex.build(active, normaliser),
                vocabulary,
                active.toArray(LexiconEntry[]::new),
                owners.stream().mapToInt(Integer::intValue).toArray(),
                isPhrase,
                isDerived);
    }

    /**
     * Every occurrence of every entry in the candidates of one input, ordered by span. An occurrence
     * is reported once however many candidates, spellings, readings or overlapping hits found it: hits
     * of one entry whose original spans overlap merge into the span covering them all. It scores 1.0
     * when the primary candidate contains a spelling as curated, {@link #DERIVED_SCORE} otherwise. A hit inside an occurrence
     * of one of its own entry's allow-phrases, found in any candidate, is cancelled.
     *
     * <p>An entry with a fuzzy tolerance also hits where a word of a candidate is 1 to that many
     * edits from a spelling. A fuzzy hit is dropped when the vocabulary lists its aligned text, the
     * word holding it, or a word or token of the primary candidate whose original span contains it;
     * a hit straddling several benign words of the flat candidate stays. A universal entry's hit is
     * kept instead and marked {@linkplain LexiconMatch#nearBenign() near-benign}. An occurrence with
     * any exact hit is exact; one found only fuzzily scores {@link #FUZZY_SCORE} and carries the
     * fewest edits, and is near-benign only when every hit in it is.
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
        List<Hit> fuzzyHits = new ArrayList<>();
        for (NormalisedText candidate : candidates) {
            boolean primary = candidate.isPrimary();
            boolean flat = candidate.derivedBy(Step.FLAT);
            automaton.search(candidate, (pattern, start, end) -> {
                int entry = entryOfPattern[pattern];
                if (binds(entries[entry].matchMode(), flat, candidate, start, end)) {
                    // Only the input and the spelling agreeing as written is exact; any reading on either side is
                    // derived.
                    double score = primary && !isDerived[pattern] ? PRIMARY_SCORE : DERIVED_SCORE;
                    Hit hit = new Hit(
                            entry, candidate.originalStart(start), candidate.originalEnd(end - 1), score, 0, false);
                    (isPhrase[pattern] ? phrases : hits).add(hit);
                }
            });
        }
        fuzzy.search(candidates, (candidate, entry, start, end, distance, wordStart, wordEnd) -> {
            // kinds() allocates, so the guard runs only on the rare fuzzy hit.
            boolean benign = !vocabulary.kinds(candidate, start, end).isEmpty()
                    || !vocabulary.kinds(candidate, wordStart, wordEnd).isEmpty();
            if (!benign || entries[entry].isUniversal()) {
                fuzzyHits.add(new Hit(
                        entry,
                        candidate.originalStart(start),
                        candidate.originalEnd(end - 1),
                        FUZZY_SCORE,
                        distance,
                        benign));
            }
        });
        if (!fuzzyHits.isEmpty()) {
            List<int[]> benignSpans = benignSpans(candidates.getFirst());
            for (Hit hit : fuzzyHits) {
                if (hit.nearBenign() || !inside(hit, benignSpans)) {
                    hits.add(hit);
                } else if (entries[hit.entry()].isUniversal()) {
                    hits.add(hit.markedNearBenign());
                }
            }
        }
        return hits.isEmpty() ? List.of() : occurrences(hits, phrases);
    }

    /**
     * Original spans of the primary candidate's words and tokens that the vocabulary lists. Derived
     * readings of a benign word (its marks stripped, its digits read as letters) are not listed
     * themselves, so fuzzy hits in them are judged by the word as written.
     */
    private List<int[]> benignSpans(NormalisedText primary) {
        List<int[]> spans = new ArrayList<>();
        Words.Spans listed = (start, end) -> {
            if (!vocabulary.kinds(primary, start, end).isEmpty()) {
                spans.add(new int[] {primary.originalStart(start), primary.originalEnd(end - 1)});
            }
        };
        Words.forEach(primary, listed);
        Words.forEachToken(primary, listed);
        return spans;
    }

    private static boolean inside(Hit hit, List<int[]> spans) {
        for (int[] span : spans) {
            if (span[0] <= hit.start() && hit.end() <= span[1]) {
                return true;
            }
        }
        return false;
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
                        Math.max(current.score(), hit.score()),
                        Math.min(current.distance(), hit.distance()),
                        current.nearBenign() && hit.nearBenign());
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
        return new LexiconMatch(
                entries[hit.entry()], hit.start(), hit.end(), hit.score(), hit.distance(), hit.nearBenign());
    }

    /**
     * One hit of a term or phrase in original code points, before phrases and overlaps are resolved;
     * {@code distance} is 0 for an exact hit, and {@code nearBenign} marks a universal entry's fuzzy
     * hit on a benign word.
     */
    private record Hit(int entry, int start, int end, double score, int distance, boolean nearBenign) {

        Hit markedNearBenign() {
            return new Hit(entry, start, end, score, distance, true);
        }
    }
}
