package za.co.screenwise.core.match;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import za.co.screenwise.core.data.LexiconEntry;
import za.co.screenwise.core.data.LexiconLoader;
import za.co.screenwise.core.data.MatchMode;
import za.co.screenwise.core.normalise.NormalisedText;
import za.co.screenwise.core.normalise.Normaliser;
import za.co.screenwise.core.normalise.Step;
import za.co.screenwise.core.normalise.Words;
import za.co.screenwise.core.taxonomy.Severity;

/**
 * Bounded edit-distance matching of the lexicon entries that allow it (docs/design/04-tier1-pipeline.md,
 * section 5.2). Distance is optimal string alignment: substitution, insertion, deletion and a swap of
 * two neighbours each cost 1. Built once per snapshot; immutable and thread-safe.
 *
 * <p>The spellings sit in two code-point tries. Matching one word walks a trie depth first and
 * computes one row of the distance table per node, so spellings sharing a prefix share its rows,
 * and a subtree is left once its row cannot come back within the largest tolerance under it. The
 * cost follows the word and the tolerance, not the size of the lexicon. The <em>anchored</em> trie
 * aligns a spelling from the start of the word (whole word, prefix); the <em>floating</em> trie lets
 * it start anywhere in the word (stem, anywhere) and remembers where the best alignment began.
 *
 * <p>Only one word of a candidate is compared at a time, with the matchers' word boundaries. In the
 * flat candidate ({@link Step#FLAT}), which is one word, every mode but {@code ANYWHERE} must cover
 * all of it. A spelling of several words is never fuzzy-matched.
 */
final class FuzzyIndex {

    /** Receives each hit, in code points of the candidate, end exclusive. */
    @FunctionalInterface
    interface Hits {
        /**
         * One hit.
         *
         * @param entry the entry's position in the list the index was built from
         * @param distance edits from the spelling, 1 up to the entry's tolerance
         * @param wordStart start of the word holding the hit
         * @param wordEnd end of the word holding the hit
         */
        void hit(int entry, int start, int end, int distance, int wordStart, int wordEnd);
    }

    private final Trie anchored;
    private final Trie floating;

    private FuzzyIndex(Trie anchored, Trie floating) {
        this.anchored = anchored;
        this.floating = floating;
    }

    /**
     * Indexes the spellings of every entry with a tolerance above 0, in their primary normalised
     * form. Entries built from the database never passed {@link LexiconLoader}, so the loader's rule
     * is applied again here: a spelling of an entry below HIGH, one shorter than {@link
     * LexiconLoader#minimumFuzzyLength} or one of several words is not fuzzy-matched.
     *
     * @throws IllegalArgumentException if a tolerance is above 2
     */
    static FuzzyIndex build(List<LexiconEntry> entries, Normaliser normaliser) {
        TrieBuilder anchored = new TrieBuilder(false);
        TrieBuilder floating = new TrieBuilder(true);
        for (int e = 0; e < entries.size(); e++) {
            LexiconEntry entry = entries.get(e);
            if (entry.fuzzyTolerance() == 0 || !entry.severity().isAtLeast(Severity.HIGH)) {
                continue;
            }
            int minimum = LexiconLoader.minimumFuzzyLength(entry.fuzzyTolerance());
            List<String> spellings = new ArrayList<>(entry.variants());
            spellings.addFirst(entry.term());
            for (String spelling : spellings) {
                NormalisedText form = normaliser.normalise(spelling).getFirst();
                if (form.length() < minimum || !isOneWord(form)) {
                    continue;
                }
                int[] pattern = form.text().codePoints().toArray();
                Terminal terminal = new Terminal(e, entry.fuzzyTolerance(), entry.matchMode());
                if (entry.matchMode() != MatchMode.ANYWHERE) {
                    anchored.add(pattern, terminal);
                }
                if (entry.matchMode() == MatchMode.STEM || entry.matchMode() == MatchMode.ANYWHERE) {
                    floating.add(pattern, terminal);
                }
            }
        }
        return new FuzzyIndex(anchored.build(), floating.build());
    }

    /** Reports every fuzzy hit in {@code candidate}: per word and spelling, the alignments at the smallest distance. */
    void search(NormalisedText candidate, Hits hits) {
        if (anchored.isEmpty() && floating.isEmpty()) {
            return;
        }
        boolean flat = candidate.derivedBy(Step.FLAT);
        int maxDepth = Math.max(anchored.maxDepth, floating.maxDepth);
        Rows rows = new Rows(maxDepth, candidate.length());
        Words.forEach(candidate, (start, end) -> {
            anchored.walk(candidate, start, end, flat, rows, hits);
            floating.walk(candidate, start, end, flat, rows, hits);
        });
    }

    private static boolean isOneWord(NormalisedText form) {
        int[] words = {0, 0};
        Words.forEach(form, (start, end) -> {
            words[0]++;
            words[1] = end - start;
        });
        return words[0] == 1 && words[1] == form.length();
    }

    /** One spelling ending at a trie node: its entry, the entry's tolerance and match mode. */
    private record Terminal(int entry, int tolerance, MatchMode mode) {}

    /**
     * Scratch rows of the distance table for one candidate: row {@code i} is the spelling's first
     * {@code i} code points against the word, and {@code start} holds where each alignment began.
     */
    private static final class Rows {
        final int[][] distance;
        final int[][] start;
        final int[] path;

        Rows(int maxDepth, int width) {
            distance = new int[maxDepth + 1][width + 1];
            start = new int[maxDepth + 1][width + 1];
            path = new int[maxDepth + 1];
        }
    }

    private static final class Trie {

        private static final int ROOT = 0;

        private final boolean floating;
        /** Code point on the edge into each node. */
        private final int[] label;
        /** Children of a node are the nodes {@code childStart[n]} to {@code childEnd[n] - 1}. */
        private final int[] childStart;

        private final int[] childEnd;
        /** Largest tolerance of a spelling in each node's subtree, the node's own included. */
        private final int[] reach;

        private final Terminal[][] terminals;
        final int maxDepth;

        private Trie(
                boolean floating,
                int[] label,
                int[] childStart,
                int[] childEnd,
                int[] reach,
                Terminal[][] terminals,
                int maxDepth) {
            this.floating = floating;
            this.label = label;
            this.childStart = childStart;
            this.childEnd = childEnd;
            this.reach = reach;
            this.terminals = terminals;
            this.maxDepth = maxDepth;
        }

        boolean isEmpty() {
            return childStart[ROOT] == childEnd[ROOT];
        }

        void walk(NormalisedText text, int wordStart, int wordEnd, boolean flat, Rows rows, Hits hits) {
            if (isEmpty()) {
                return;
            }
            int width = wordEnd - wordStart;
            int[] first = rows.distance[0];
            int[] firstStart = rows.start[0];
            for (int j = 0; j <= width; j++) {
                first[j] = floating ? 0 : j;
                firstStart[j] = j;
            }
            descend(ROOT, 0, text, wordStart, width, flat, rows, hits);
        }

        private void descend(
                int node,
                int depth,
                NormalisedText text,
                int wordStart,
                int width,
                boolean flat,
                Rows rows,
                Hits hits) {
            for (int child = childStart[node]; child < childEnd[node]; child++) {
                int i = depth + 1;
                rows.path[i] = label[child];
                int least = row(i, text, wordStart, width, rows);
                if (least > reach[child]) {
                    continue;
                }
                for (Terminal terminal : terminals[child]) {
                    report(terminal, i, text, wordStart, width, flat, rows, hits);
                }
                descend(child, i, text, wordStart, width, flat, rows, hits);
            }
        }

        /** Fills row {@code i} and returns its smallest value. */
        private static int row(int i, NormalisedText text, int wordStart, int width, Rows rows) {
            int[] above = rows.distance[i - 1];
            int[] aboveStart = rows.start[i - 1];
            int[] current = rows.distance[i];
            int[] currentStart = rows.start[i];
            int letter = rows.path[i];
            current[0] = i;
            currentStart[0] = 0;
            int least = i;
            for (int j = 1; j <= width; j++) {
                int at = text.codePointAt(wordStart + j - 1);
                int best = above[j - 1] + (letter == at ? 0 : 1);
                int began = aboveStart[j - 1];
                if (i > 1
                        && j > 1
                        && letter == text.codePointAt(wordStart + j - 2)
                        && rows.path[i - 1] == at
                        && rows.distance[i - 2][j - 2] + 1 < best) {
                    best = rows.distance[i - 2][j - 2] + 1;
                    began = rows.start[i - 2][j - 2];
                }
                if (above[j] + 1 < best) {
                    best = above[j] + 1;
                    began = aboveStart[j];
                }
                if (current[j - 1] + 1 < best) {
                    best = current[j - 1] + 1;
                    began = currentStart[j - 1];
                }
                current[j] = best;
                currentStart[j] = began;
                least = Math.min(least, best);
            }
            return least;
        }

        private void report(
                Terminal terminal,
                int i,
                NormalisedText text,
                int wordStart,
                int width,
                boolean flat,
                Rows rows,
                Hits hits) {
            int[] distances = rows.distance[i];
            int tolerance = terminal.tolerance();
            boolean wholeWord;
            if (floating) {
                if (flat && terminal.mode() != MatchMode.ANYWHERE) {
                    return;
                }
                wholeWord = false;
            } else {
                if (!flat && terminal.mode() == MatchMode.STEM) {
                    return;
                }
                wholeWord = flat || terminal.mode() == MatchMode.WHOLE_WORD;
            }
            int wordEnd = wordStart + width;
            if (wholeWord) {
                int distance = distances[width];
                // The flat candidate is one word; the check is the exact matcher's, so the two cannot drift.
                boolean covers = !flat || Words.noWordsOutside(text, wordStart, wordEnd);
                if (distance >= 1 && distance <= tolerance && covers) {
                    hits.hit(terminal.entry(), wordStart, wordEnd, distance, wordStart, wordEnd);
                }
                return;
            }
            // Alignments within tolerance, by end; overlapping ones form a group, which reports its best.
            int bestStart = -1;
            int bestEnd = -1;
            int best = Integer.MAX_VALUE;
            int groupEnd = -1;
            for (int j = 1; j <= width; j++) {
                int distance = distances[j];
                int began = floating ? rows.start[i][j] : 0;
                if (distance > tolerance || began >= j) {
                    continue;
                }
                if (began >= groupEnd && best != Integer.MAX_VALUE) {
                    emit(terminal, best, wordStart + bestStart, wordStart + bestEnd, wordStart, wordEnd, hits);
                    best = Integer.MAX_VALUE;
                }
                if (distance < best
                        || (distance == best
                                && (began < bestStart || (began == bestStart && j - began > bestEnd - bestStart)))) {
                    best = distance;
                    bestStart = began;
                    bestEnd = j;
                }
                groupEnd = Math.max(groupEnd, j);
            }
            if (best != Integer.MAX_VALUE) {
                emit(terminal, best, wordStart + bestStart, wordStart + bestEnd, wordStart, wordEnd, hits);
            }
        }

        /** A group whose best alignment is exact is the exact matcher's. */
        private static void emit(
                Terminal terminal, int distance, int start, int end, int wordStart, int wordEnd, Hits hits) {
            if (distance > 0) {
                hits.hit(terminal.entry(), start, end, distance, wordStart, wordEnd);
            }
        }
    }

    /** Collects spellings, then lays the trie out breadth first so each node's children are contiguous. */
    private static final class TrieBuilder {

        private final boolean floating;
        // Build-time structures may box; matching never touches them.
        private final List<Map<Integer, Integer>> children = new ArrayList<>();
        private final List<List<Terminal>> terminals = new ArrayList<>();

        TrieBuilder(boolean floating) {
            this.floating = floating;
            node();
        }

        private int node() {
            children.add(new TreeMap<>());
            terminals.add(new ArrayList<>());
            return children.size() - 1;
        }

        void add(int[] pattern, Terminal terminal) {
            int node = 0;
            for (int codePoint : pattern) {
                Integer next = children.get(node).get(codePoint);
                if (next == null) {
                    next = node();
                    children.get(node).put(codePoint, next);
                }
                node = next;
            }
            terminals.get(node).add(terminal);
        }

        Trie build() {
            int size = children.size();
            int[] order = new int[size];
            int[] label = new int[size];
            int[] depth = new int[size];
            int[] childStart = new int[size];
            int[] childEnd = new int[size];
            int[] newId = new int[size];
            ArrayDeque<Integer> queue = new ArrayDeque<>();
            queue.add(0);
            int assigned = 1;
            int visited = 0;
            while (!queue.isEmpty()) {
                int old = queue.poll();
                order[visited++] = old;
                int id = newId[old];
                childStart[id] = assigned;
                for (Map.Entry<Integer, Integer> edge : children.get(old).entrySet()) {
                    int child = edge.getValue();
                    newId[child] = assigned;
                    label[assigned] = edge.getKey();
                    depth[assigned] = depth[id] + 1;
                    assigned++;
                    queue.add(child);
                }
                childEnd[id] = assigned;
            }
            Terminal[][] ends = new Terminal[size][];
            int[] reach = new int[size];
            int maxDepth = 0;
            // Breadth-first order visits parents before children, so walking it backwards sees every child first.
            for (int k = size - 1; k >= 0; k--) {
                int old = order[k];
                int id = newId[old];
                ends[id] = terminals.get(old).toArray(Terminal[]::new);
                for (Terminal terminal : ends[id]) {
                    reach[id] = Math.max(reach[id], terminal.tolerance());
                }
                for (int child = childStart[id]; child < childEnd[id]; child++) {
                    reach[id] = Math.max(reach[id], reach[child]);
                }
                maxDepth = Math.max(maxDepth, depth[id]);
            }
            return new Trie(floating, label, childStart, childEnd, reach, ends, maxDepth);
        }
    }
}
