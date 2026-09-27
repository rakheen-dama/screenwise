package za.co.screenwise.core.match;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;
import za.co.screenwise.core.data.LexiconEntry;
import za.co.screenwise.core.data.LexiconLoader;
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
 * <p>The spellings sit in code-point tries. Matching one word walks a trie depth first; each node
 * adds one row of the distance table between the spelling so far and the word, so spellings sharing
 * a prefix share its rows, and a subtree is left once no column of its row is within the largest
 * tolerance under it. A row is kept as one bit set per distance {@code d} up to the tolerance, bit
 * {@code j} saying that an alignment ending at column {@code j} costs at most {@code d}; a row of a
 * 100 code point word is then a few operations on two {@code long}s rather than 100 cells. An
 * <em>anchored</em> trie aligns a spelling from the start of the word (a whole word, a prefix); a
 * <em>floating</em> trie lets it start anywhere in the word (stem, anywhere), and where one hits, a
 * plain table along that spelling alone recovers where each alignment began.
 *
 * <p>Only one word of a candidate is compared at a time, with the matchers' word boundaries, and a
 * word met in several candidates is searched once per call. Each mode has its own tries for normal
 * and for flat candidates ({@link Step#FLAT}), so a walk never visits spellings that could not
 * report: in the flat candidate, which is one word, every mode but {@code ANYWHERE} must cover all
 * of it. A spelling of several words is never fuzzy-matched.
 */
final class FuzzyIndex {

    /** Receives each hit, in code points of its candidate, end exclusive. */
    @FunctionalInterface
    interface Hits {
        /**
         * One hit.
         *
         * @param candidate the candidate it was found in
         * @param entry the entry's position in the list the index was built from
         * @param start first code point of the aligned text
         * @param end code point just past the aligned text
         * @param distance edits from the spelling, 1 up to the entry's tolerance
         * @param wordStart start of the word holding the hit
         * @param wordEnd end of the word holding the hit
         */
        void hit(NormalisedText candidate, int entry, int start, int end, int distance, int wordStart, int wordEnd);
    }

    /** The loader's largest tolerance; rows keep one bit set per distance up to it. */
    private static final int MAX_TOLERANCE = LexiconLoader.MAX_FUZZY_TOLERANCE;

    /** A found hit is packed as entry, start and end within the word, distance, and 1 if it must cover the candidate. */
    private static final int FIELDS = 5;

    private static final int[] NO_HITS = {};

    /** The tries walked for a word of a normal candidate, and for the flat candidate; empty ones left out. */
    private final Trie[] wordTries;

    private final Trie[] flatTries;
    private final int maxDepth;

    private FuzzyIndex(Trie[] wordTries, Trie[] flatTries) {
        this.wordTries = wordTries;
        this.flatTries = flatTries;
        int depth = 0;
        for (Trie trie : wordTries) {
            depth = Math.max(depth, trie.maxDepth);
        }
        for (Trie trie : flatTries) {
            depth = Math.max(depth, trie.maxDepth);
        }
        this.maxDepth = depth;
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
        // One trie per kind and tolerance: a tolerance-1 subtree prunes a level earlier when no
        // tolerance-2 spelling shares its prefix.
        TrieBuilder[] wordAnchored = builders(false);
        TrieBuilder[] wordFloating = builders(true);
        TrieBuilder[] flatAnchored = builders(false);
        TrieBuilder[] flatFloating = builders(true);
        for (int e = 0; e < entries.size(); e++) {
            LexiconEntry entry = entries.get(e);
            int tolerance = entry.fuzzyTolerance();
            if (tolerance == 0 || !entry.severity().isAtLeast(Severity.HIGH)) {
                continue;
            }
            int minimum = LexiconLoader.minimumFuzzyLength(tolerance);
            List<String> spellings = new ArrayList<>(entry.variants());
            spellings.addFirst(entry.term());
            for (String spelling : spellings) {
                NormalisedText form = normaliser.normalise(spelling).getFirst();
                if (form.length() < minimum || !isOneWord(form)) {
                    continue;
                }
                int[] pattern = form.text().codePoints().toArray();
                Terminal whole = new Terminal(e, tolerance, true);
                Terminal partial = new Terminal(e, tolerance, false);
                int t = tolerance - 1;
                switch (entry.matchMode()) {
                    case WHOLE_WORD -> {
                        wordAnchored[t].add(pattern, whole);
                        flatAnchored[t].add(pattern, whole);
                    }
                    case PREFIX -> {
                        wordAnchored[t].add(pattern, partial);
                        flatAnchored[t].add(pattern, whole);
                    }
                    case STEM -> {
                        wordFloating[t].add(pattern, partial);
                        flatAnchored[t].add(pattern, whole);
                    }
                    case ANYWHERE -> {
                        wordFloating[t].add(pattern, partial);
                        flatFloating[t].add(pattern, partial);
                    }
                }
            }
        }
        return new FuzzyIndex(tries(wordAnchored, wordFloating), tries(flatAnchored, flatFloating));
    }

    private static TrieBuilder[] builders(boolean floating) {
        TrieBuilder[] builders = new TrieBuilder[MAX_TOLERANCE];
        for (int t = 0; t < MAX_TOLERANCE; t++) {
            builders[t] = new TrieBuilder(floating);
        }
        return builders;
    }

    private static Trie[] tries(TrieBuilder[] anchored, TrieBuilder[] floating) {
        List<Trie> tries = new ArrayList<>();
        for (TrieBuilder builder : List.of(anchored[0], anchored[1], floating[0], floating[1])) {
            Trie trie = builder.build();
            if (!trie.isEmpty()) {
                tries.add(trie);
            }
        }
        return tries.toArray(Trie[]::new);
    }

    /**
     * Reports every fuzzy hit in the candidates of one input. Per word and spelling, overlapping
     * alignments within tolerance form a group that reports its best: the smallest distance, then the
     * leftmost start, then the longest span, which covers a substituted last letter. A group whose
     * best is exact reports nothing; that hit is the exact matcher's.
     */
    void search(List<NormalisedText> candidates, Hits hits) {
        if (wordTries.length == 0 && flatTries.length == 0) {
            return;
        }
        Scratch scratch = new Scratch(maxDepth);
        Map<String, int[]> searched = new HashMap<>();
        for (NormalisedText candidate : candidates) {
            boolean flat = candidate.derivedBy(Step.FLAT);
            Trie[] tries = flat ? flatTries : wordTries;
            Words.forEach(candidate, (start, end) -> {
                String key = key(candidate, start, end, flat);
                int[] found = searched.get(key);
                if (found == null) {
                    scratch.load(candidate, start, end);
                    for (Trie trie : tries) {
                        trie.walk(scratch);
                    }
                    found = scratch.found();
                    searched.put(key, found);
                }
                for (int k = 0; k < found.length; k += FIELDS) {
                    // The exact matcher's rule for the flat candidate, so the two cannot drift.
                    if (found[k + 4] == 1 && flat && !Words.noWordsOutside(candidate, start, end)) {
                        continue;
                    }
                    hits.hit(candidate, found[k], start + found[k + 1], start + found[k + 2], found[k + 3], start, end);
                }
            });
        }
    }

    private static String key(NormalisedText candidate, int start, int end, boolean flat) {
        StringBuilder key = new StringBuilder(end - start + 1).append(flat ? 'F' : 'W');
        for (int i = start; i < end; i++) {
            key.appendCodePoint(candidate.codePointAt(i));
        }
        return key.toString();
    }

    private static boolean isOneWord(NormalisedText form) {
        int[] words = {0, 0};
        Words.forEach(form, (start, end) -> {
            words[0]++;
            words[1] = end - start;
        });
        return words[0] == 1 && words[1] == form.length();
    }

    /**
     * One spelling ending at a trie node: its entry, the entry's tolerance, and whether it must be
     * the whole word (or, in the flat candidate, the whole candidate) rather than a prefix or a part.
     */
    private record Terminal(int entry, int tolerance, boolean whole) {}

    /**
     * Scratch space for one search. For the loaded word: its code points, and for each distinct code
     * point a mask with bit {@code j} set where column {@code j} holds it. For the walk: the bit rows
     * (row {@code i}, distance {@code d} at offset {@code d * words}), the path's code points and
     * masks, and a plain table with alignment starts for floating hits. Then the hits found. Every
     * array grows to the widest word loaded, never to the widest candidate, and the plain table only
     * once a floating spelling hits, so a long input that matches nothing allocates little.
     */
    private static final class Scratch {
        private static final int[][] NO_TABLE = new int[0][];

        int[] word = new int[16];
        int width;
        int words;
        long lastWord;
        private int[] keys = new int[16];
        private int[] maskOfColumn = new int[16];
        private long[] masks = new long[16];
        int distinct;
        /** Mask index of each ASCII code point in the loaded word, -1 when absent; the common case skips a scan. */
        private final int[] ascii = new int[128];

        final long[][] bits;
        final int[] path;
        final int[] pathMask;
        int[][] distance = NO_TABLE;
        int[][] start = NO_TABLE;
        private int[] found = new int[FIELDS * 4];
        private int size;

        Scratch(int maxDepth) {
            bits = new long[maxDepth + 1][MAX_TOLERANCE + 1];
            path = new int[maxDepth + 1];
            pathMask = new int[maxDepth + 1];
            Arrays.fill(ascii, -1);
        }

        /** Columns 0 to {@code width}, one bit each. */
        private static int wordsFor(int width) {
            return (width + 64) >>> 6;
        }

        void load(NormalisedText text, int from, int to) {
            width = to - from;
            words = wordsFor(width);
            int lastBits = width + 1 - 64 * (words - 1);
            lastWord = lastBits == 64 ? -1L : (1L << lastBits) - 1;
            for (int m = 0; m < distinct; m++) {
                if (keys[m] < ascii.length) {
                    ascii[keys[m]] = -1;
                }
            }
            distinct = 0;
            if (word.length < width) {
                word = new int[width];
                keys = new int[width];
                maskOfColumn = new int[width];
            }
            for (int j = 0; j < width; j++) {
                int codePoint = text.codePointAt(from + j);
                word[j] = codePoint;
                int mask = maskOf(codePoint);
                if (mask < 0) {
                    mask = distinct++;
                    keys[mask] = codePoint;
                    if (codePoint < ascii.length) {
                        ascii[codePoint] = mask;
                    }
                }
                maskOfColumn[j] = mask;
            }
            if (masks.length < distinct * words) {
                masks = new long[distinct * words];
            }
            Arrays.fill(masks, 0, distinct * words, 0L);
            for (int j = 1; j <= width; j++) {
                masks[maskOfColumn[j - 1] * words + (j >>> 6)] |= 1L << (j & 63);
            }
            int row = (MAX_TOLERANCE + 1) * words;
            if (bits[0].length < row) {
                for (int i = 0; i < bits.length; i++) {
                    bits[i] = new long[row];
                }
            }
            size = 0;
        }

        /** Makes the plain table wide enough for the loaded word. */
        void plainTable() {
            if (distance.length == 0 || distance[0].length < width + 1) {
                distance = new int[path.length][width + 1];
                start = new int[path.length][width + 1];
            }
        }

        /** The index of the mask of {@code codePoint}, or -1 when the word does not hold it. */
        int maskOf(int codePoint) {
            if (codePoint < ascii.length) {
                return ascii[codePoint];
            }
            for (int m = 0; m < distinct; m++) {
                if (keys[m] == codePoint) {
                    return m;
                }
            }
            return -1;
        }

        long mask(int mask, int w) {
            return mask < 0 ? 0L : masks[mask * words + w];
        }

        void add(int entry, int from, int to, int distance, boolean whole) {
            if (size + FIELDS > found.length) {
                found = Arrays.copyOf(found, found.length * 2);
            }
            found[size] = entry;
            found[size + 1] = from;
            found[size + 2] = to;
            found[size + 3] = distance;
            found[size + 4] = whole ? 1 : 0;
            size += FIELDS;
        }

        int[] found() {
            return size == 0 ? NO_HITS : Arrays.copyOf(found, size);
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
        /**
         * Shortest word any spelling in the subtree could match: its length less its tolerance. An
         * alignment within {@code t} edits of {@code m} code points uses at least {@code m - t} of the word.
         */
        private final int[] shortest;
        /** Longest word any spelling in the subtree could match: its length plus its tolerance, unbounded for a part. */
        private final int[] longest;

        private final Terminal[][] terminals;
        final int maxDepth;
        /** The code points of every spelling: ASCII ones flagged, others sorted for a binary search. */
        private final boolean[] asciiAlphabet;

        private final int[] otherAlphabet;

        private Trie(
                boolean floating,
                int[] label,
                int[] childStart,
                int[] childEnd,
                int[] reach,
                int[] shortest,
                int[] longest,
                Terminal[][] terminals,
                int maxDepth,
                boolean[] asciiAlphabet,
                int[] otherAlphabet) {
            this.floating = floating;
            this.label = label;
            this.childStart = childStart;
            this.childEnd = childEnd;
            this.reach = reach;
            this.shortest = shortest;
            this.longest = longest;
            this.terminals = terminals;
            this.maxDepth = maxDepth;
            this.asciiAlphabet = asciiAlphabet;
            this.otherAlphabet = otherAlphabet;
        }

        boolean isEmpty() {
            return childStart[ROOT] == childEnd[ROOT];
        }

        /** Adds this trie's hits in the loaded word to the scratch. */
        void walk(Scratch s) {
            if (isEmpty() || !fits(ROOT, s.width) || !enoughLetters(s)) {
                return;
            }
            // Row 0 is the empty spelling: free anywhere when floating, j edits at column j when anchored.
            long[] first = s.bits[0];
            for (int d = 0; d <= reach[ROOT]; d++) {
                for (int w = 0; w < s.words; w++) {
                    long all = w == s.words - 1 ? s.lastWord : -1L;
                    int upTo = d - 64 * w;
                    long anchored = upTo >= 63 ? -1L : upTo < 0 ? 0L : (1L << (upTo + 1)) - 1;
                    first[d * s.words + w] = floating ? all : anchored & all;
                }
            }
            descend(ROOT, 0, s);
        }

        private void descend(int node, int depth, Scratch s) {
            int i = depth + 1;
            for (int child = childStart[node]; child < childEnd[node]; child++) {
                if (!fits(child, s.width)) {
                    continue;
                }
                s.path[i] = label[child];
                s.pathMask[i] = s.maskOf(label[child]);
                boolean alive = switch (s.words) {
                    case 1 -> shortRow(i, reach[ROOT], reach[child], s);
                    case 2 -> pairRow(i, reach[ROOT], reach[child], s);
                    default -> row(i, reach[ROOT], reach[child], s);
                };
                if (!alive) {
                    continue;
                }
                for (Terminal terminal : terminals[child]) {
                    report(terminal, i, s);
                }
                descend(child, i, s);
            }
        }

        /**
         * An alignment within {@code t} edits of {@code m} code points matches at least {@code m - t}
         * of them (a swapped pair matches both), each a code point of some spelling; a word holding
         * fewer such code points than the shortest spelling needs cannot hit.
         */
        private boolean enoughLetters(Scratch s) {
            int needed = shortest[ROOT];
            int held = 0;
            for (int j = 0; j < s.width && held < needed; j++) {
                int codePoint = s.word[j];
                boolean known = codePoint < asciiAlphabet.length
                        ? asciiAlphabet[codePoint]
                        : Arrays.binarySearch(otherAlphabet, codePoint) >= 0;
                if (known) {
                    held++;
                }
            }
            return held >= needed;
        }

        private boolean fits(int node, int width) {
            return shortest[node] <= width && width <= longest[node];
        }

        /**
         * Fills bit row {@code i} for distances 0 to {@code tolerance} and says whether any column is
         * within {@code alive}. Column {@code j} is within {@code d} when the previous row is within
         * {@code d} at {@code j - 1} and the letters match; or within {@code d - 1} at {@code j - 1}
         * (substitution) or at {@code j} (the spelling's letter unmatched); or this row is within
         * {@code d - 1} at {@code j - 1} (the word's letter unmatched); or two rows up is within
         * {@code d - 1} at {@code j - 2} and the two letters are swapped.
         */
        private static boolean row(int i, int tolerance, int alive, Scratch s) {
            int words = s.words;
            long[] above = s.bits[i - 1];
            long[] current = s.bits[i];
            long[] twoAbove = s.bits[Math.max(0, i - 2)];
            int letter = s.pathMask[i];
            int previous = i >= 2 ? s.pathMask[i - 1] : -1;
            boolean swaps = i >= 2 && letter >= 0 && previous >= 0;
            for (int d = 0; d <= tolerance; d++) {
                int at = d * words;
                int below = at - words;
                for (int w = 0; w < words; w++) {
                    long x = shift(above, at, w, 1) & s.mask(letter, w);
                    if (d > 0) {
                        x |= shift(above, below, w, 1) | above[below + w] | shift(current, below, w, 1);
                        if (swaps) {
                            long letterBefore = (s.mask(letter, w) << 1) | (w == 0 ? 0L : s.mask(letter, w - 1) >>> 63);
                            x |= shift(twoAbove, below, w, 2) & s.mask(previous, w) & letterBefore;
                        }
                    }
                    current[at + w] = w == words - 1 ? x & s.lastWord : x;
                }
            }
            for (int w = 0; w < words; w++) {
                if (current[alive * words + w] != 0) {
                    return true;
                }
            }
            return false;
        }

        /** {@link #row} for a word shorter than 64 code points, where each bit set is one {@code long}. */
        private static boolean shortRow(int i, int tolerance, int alive, Scratch s) {
            long[] above = s.bits[i - 1];
            long[] current = s.bits[i];
            long[] twoAbove = s.bits[Math.max(0, i - 2)];
            long letter = s.mask(s.pathMask[i], 0);
            long swap = i >= 2 ? (letter << 1) & s.mask(s.pathMask[i - 1], 0) : 0L;
            long last = s.lastWord;
            current[0] = (above[0] << 1) & letter & last;
            for (int d = 1; d <= tolerance; d++) {
                long lower = above[d - 1];
                long matched = (above[d] << 1) & letter;
                long edited = (lower << 1) | lower | (current[d - 1] << 1);
                long swapped = (twoAbove[d - 1] << 2) & swap;
                current[d] = (matched | edited | swapped) & last;
            }
            return current[alive] != 0;
        }

        /**
         * {@link #row} for a word of 64 to 127 code points, where each bit set is two {@code long}s: the
         * flat candidate of a full-length input. Bits shifted out of the low half carry into the high.
         */
        private static boolean pairRow(int i, int tolerance, int alive, Scratch s) {
            long[] above = s.bits[i - 1];
            long[] current = s.bits[i];
            long[] twoAbove = s.bits[Math.max(0, i - 2)];
            long letterLow = s.mask(s.pathMask[i], 0);
            long letterHigh = s.mask(s.pathMask[i], 1);
            long swapLow = 0L;
            long swapHigh = 0L;
            if (i >= 2) {
                swapLow = (letterLow << 1) & s.mask(s.pathMask[i - 1], 0);
                swapHigh = ((letterHigh << 1) | (letterLow >>> 63)) & s.mask(s.pathMask[i - 1], 1);
            }
            long last = s.lastWord;
            current[0] = (above[0] << 1) & letterLow;
            current[1] = ((above[1] << 1) | (above[0] >>> 63)) & letterHigh & last;
            for (int d = 1; d <= tolerance; d++) {
                int at = 2 * d;
                int below = at - 2;
                long lowerLow = above[below];
                long lowerHigh = above[below + 1];
                long matchedLow = (above[at] << 1) & letterLow;
                long matchedHigh = ((above[at + 1] << 1) | (above[at] >>> 63)) & letterHigh;
                long editedLow = (lowerLow << 1) | lowerLow | (current[below] << 1);
                long editedHigh = ((lowerHigh << 1) | (lowerLow >>> 63))
                        | lowerHigh
                        | ((current[below + 1] << 1) | (current[below] >>> 63));
                long swappedLow = (twoAbove[below] << 2) & swapLow;
                long swappedHigh = ((twoAbove[below + 1] << 2) | (twoAbove[below] >>> 62)) & swapHigh;
                current[at] = matchedLow | editedLow | swappedLow;
                current[at + 1] = (matchedHigh | editedHigh | swappedHigh) & last;
            }
            return (current[2 * alive] | current[2 * alive + 1]) != 0;
        }

        /** Word {@code w} of the bit set at {@code offset}, shifted towards higher columns by {@code by} (1 or 2). */
        private static long shift(long[] row, int offset, int w, int by) {
            long carried = w == 0 ? 0L : row[offset + w - 1] >>> (64 - by);
            return (row[offset + w] << by) | carried;
        }

        /** The smallest distance up to {@code tolerance} at column {@code j} of row {@code i}, or {@code tolerance + 1}. */
        private static int distanceAt(int i, int j, int tolerance, Scratch s) {
            long bit = 1L << (j & 63);
            for (int d = 0; d <= tolerance; d++) {
                if ((s.bits[i][d * s.words + (j >>> 6)] & bit) != 0) {
                    return d;
                }
            }
            return tolerance + 1;
        }

        /** The last column from 1 within {@code d} in row {@code i}, or 0. */
        private static int lastColumn(int i, int d, Scratch s) {
            for (int w = s.words - 1; w >= 0; w--) {
                long x = s.bits[i][d * s.words + w];
                if (w == 0) {
                    x &= ~1L;
                }
                if (x != 0) {
                    return 64 * w + 63 - Long.numberOfLeadingZeros(x);
                }
            }
            return 0;
        }

        private void report(Terminal terminal, int i, Scratch s) {
            int tolerance = terminal.tolerance();
            if (terminal.whole()) {
                int distance = distanceAt(i, s.width, tolerance, s);
                if (distance >= 1 && distance <= tolerance) {
                    s.add(terminal.entry(), 0, s.width, distance, true);
                }
                return;
            }
            if (lastColumn(i, tolerance, s) == 0) {
                return;
            }
            if (floating) {
                reportFloating(terminal, i, s);
                return;
            }
            // A prefix: every alignment starts at column 0, so they are one group.
            if (lastColumn(i, 0, s) > 0) {
                return;
            }
            for (int d = 1; d <= tolerance; d++) {
                int end = lastColumn(i, d, s);
                if (end > 0) {
                    s.add(terminal.entry(), 0, end, d, false);
                    return;
                }
            }
        }

        /**
         * Rebuilds the plain table along this spelling alone, tracking where each alignment began,
         * and reports the best alignment of each group of overlapping ones. Only reached on a hit.
         */
        private static void reportFloating(Terminal terminal, int i, Scratch s) {
            s.plainTable();
            for (int j = 0; j <= s.width; j++) {
                s.distance[0][j] = 0;
                s.start[0][j] = j;
            }
            for (int row = 1; row <= i; row++) {
                plainRow(row, s);
            }
            int[] distances = s.distance[i];
            int tolerance = terminal.tolerance();
            int bestStart = -1;
            int bestEnd = -1;
            int best = Integer.MAX_VALUE;
            int groupEnd = -1;
            for (int j = 1; j <= s.width; j++) {
                int distance = distances[j];
                int began = s.start[i][j];
                if (distance > tolerance || began >= j) {
                    continue;
                }
                if (began >= groupEnd && best != Integer.MAX_VALUE) {
                    emit(terminal, best, bestStart, bestEnd, s);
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
                emit(terminal, best, bestStart, bestEnd, s);
            }
        }

        /** One row of the plain floating table, with the column each alignment began at. */
        private static void plainRow(int i, Scratch s) {
            int[] above = s.distance[i - 1];
            int[] aboveStart = s.start[i - 1];
            int[] current = s.distance[i];
            int[] currentStart = s.start[i];
            int letter = s.path[i];
            int previous = s.path[i - 1];
            current[0] = i;
            currentStart[0] = 0;
            for (int j = 1; j <= s.width; j++) {
                int at = s.word[j - 1];
                int best = above[j - 1] + (letter == at ? 0 : 1);
                int began = aboveStart[j - 1];
                if (i > 1 && j > 1 && letter == s.word[j - 2] && previous == at) {
                    int swapped = s.distance[i - 2][j - 2] + 1;
                    if (swapped < best) {
                        best = swapped;
                        began = s.start[i - 2][j - 2];
                    }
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
            }
        }

        /** A group whose best alignment is exact is the exact matcher's. */
        private static void emit(Terminal terminal, int distance, int start, int end, Scratch s) {
            if (distance > 0) {
                s.add(terminal.entry(), start, end, distance, false);
            }
        }
    }

    /** Collects spellings, then lays the trie out breadth first so each node's children are contiguous. */
    private static final class TrieBuilder {

        private final boolean floating;
        // Build-time structures may box; matching never touches them.
        private final List<Map<Integer, Integer>> children = new ArrayList<>();
        private final List<List<Terminal>> terminals = new ArrayList<>();
        private final boolean[] asciiAlphabet = new boolean[128];
        private final TreeSet<Integer> otherAlphabet = new TreeSet<>();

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
                if (codePoint < asciiAlphabet.length) {
                    asciiAlphabet[codePoint] = true;
                } else {
                    otherAlphabet.add(codePoint);
                }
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
            int[] shortest = new int[size];
            int[] longest = new int[size];
            int maxDepth = 0;
            // Breadth-first order visits parents before children, so walking it backwards sees every child first.
            for (int k = size - 1; k >= 0; k--) {
                int old = order[k];
                int id = newId[old];
                ends[id] = terminals.get(old).toArray(Terminal[]::new);
                shortest[id] = Integer.MAX_VALUE;
                longest[id] = Integer.MIN_VALUE;
                for (Terminal terminal : ends[id]) {
                    reach[id] = Math.max(reach[id], terminal.tolerance());
                    shortest[id] = Math.min(shortest[id], depth[id] - terminal.tolerance());
                    longest[id] = Math.max(
                            longest[id], terminal.whole() ? depth[id] + terminal.tolerance() : Integer.MAX_VALUE);
                }
                for (int child = childStart[id]; child < childEnd[id]; child++) {
                    reach[id] = Math.max(reach[id], reach[child]);
                    shortest[id] = Math.min(shortest[id], shortest[child]);
                    longest[id] = Math.max(longest[id], longest[child]);
                }
                maxDepth = Math.max(maxDepth, depth[id]);
            }
            return new Trie(
                    floating,
                    label,
                    childStart,
                    childEnd,
                    reach,
                    shortest,
                    longest,
                    ends,
                    maxDepth,
                    asciiAlphabet.clone(),
                    otherAlphabet.stream().mapToInt(Integer::intValue).toArray());
        }
    }
}
