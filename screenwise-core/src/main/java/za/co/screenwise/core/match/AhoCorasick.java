package za.co.screenwise.core.match;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import za.co.screenwise.core.normalise.NormalisedText;

/**
 * A multi-pattern matcher over code points (Aho-Corasick): one pass over the text finds every
 * occurrence of every pattern, overlapping ones included. Built once per snapshot, then read-only
 * and safe to share between threads.
 *
 * <p>Transitions are sorted {@code int} arrays searched by bisection, so a search allocates nothing
 * and boxes nothing.
 */
final class AhoCorasick {

    /** Receives each occurrence: the pattern's index in the build list and its code-point span, end exclusive. */
    @FunctionalInterface
    interface Hits {
        void hit(int pattern, int start, int end);
    }

    private static final int ROOT = 0;
    private static final int NONE = -1;

    private final int[][] labels;
    private final int[][] targets;
    private final int[] failure;
    private final int[][] outputs;
    private final int[] patternLengths;

    private AhoCorasick(int[][] labels, int[][] targets, int[] failure, int[][] outputs, int[] patternLengths) {
        this.labels = labels;
        this.targets = targets;
        this.failure = failure;
        this.outputs = outputs;
        this.patternLengths = patternLengths;
    }

    /**
     * Builds the automaton. The same pattern may appear more than once; each index is reported.
     *
     * @throws IllegalArgumentException if a pattern is empty
     */
    static AhoCorasick build(List<int[]> patterns) {
        // Build-time structures may box; searching never touches them.
        List<Map<Integer, Integer>> trie = new ArrayList<>();
        List<List<Integer>> found = new ArrayList<>();
        trie.add(new TreeMap<>());
        found.add(new ArrayList<>());
        int[] patternLengths = new int[patterns.size()];
        for (int p = 0; p < patterns.size(); p++) {
            int[] pattern = patterns.get(p);
            if (pattern.length == 0) {
                throw new IllegalArgumentException("pattern " + p + " is empty");
            }
            patternLengths[p] = pattern.length;
            int state = ROOT;
            for (int codePoint : pattern) {
                Integer next = trie.get(state).get(codePoint);
                if (next == null) {
                    next = trie.size();
                    trie.get(state).put(codePoint, next);
                    trie.add(new TreeMap<>());
                    found.add(new ArrayList<>());
                }
                state = next;
            }
            found.get(state).add(p);
        }

        int states = trie.size();
        int[][] labels = new int[states][];
        int[][] targets = new int[states][];
        for (int s = 0; s < states; s++) {
            Map<Integer, Integer> edges = trie.get(s);
            labels[s] = edges.keySet().stream().mapToInt(Integer::intValue).toArray();
            targets[s] = edges.values().stream().mapToInt(Integer::intValue).toArray();
        }

        // Breadth first, so a state's failure target is final before its children need it. A state's
        // outputs gain its failure target's outputs: the patterns that end here as suffixes.
        int[] failure = new int[states];
        int[][] outputs = new int[states][];
        outputs[ROOT] = toArray(found.get(ROOT));
        ArrayDeque<Integer> queue = new ArrayDeque<>();
        for (int child : targets[ROOT]) {
            failure[child] = ROOT;
            outputs[child] = toArray(found.get(child));
            queue.add(child);
        }
        // The automaton shares these arrays while they fill in; step() only reads failure links of
        // shallower states, which are already set.
        AhoCorasick partial = new AhoCorasick(labels, targets, failure, outputs, patternLengths);
        while (!queue.isEmpty()) {
            int state = queue.poll();
            for (int i = 0; i < labels[state].length; i++) {
                int child = targets[state][i];
                failure[child] = partial.step(failure[state], labels[state][i]);
                outputs[child] = concat(toArray(found.get(child)), outputs[failure[child]]);
                queue.add(child);
            }
        }
        return partial;
    }

    /** Reports every occurrence of every pattern in {@code text}, ordered by end position. */
    void search(NormalisedText text, Hits hits) {
        int state = ROOT;
        for (int i = 0; i < text.length(); i++) {
            state = step(state, text.codePointAt(i));
            for (int pattern : outputs[state]) {
                hits.hit(pattern, i + 1 - patternLengths[pattern], i + 1);
            }
        }
    }

    private int step(int state, int codePoint) {
        int current = state;
        while (true) {
            int next = transition(current, codePoint);
            if (next != NONE) {
                return next;
            }
            if (current == ROOT) {
                return ROOT;
            }
            current = failure[current];
        }
    }

    private int transition(int state, int codePoint) {
        int index = Arrays.binarySearch(labels[state], codePoint);
        return index >= 0 ? targets[state][index] : NONE;
    }

    private static int[] toArray(List<Integer> values) {
        return values.stream().mapToInt(Integer::intValue).toArray();
    }

    private static int[] concat(int[] first, int[] second) {
        int[] joined = Arrays.copyOf(first, first.length + second.length);
        System.arraycopy(second, 0, joined, first.length, second.length);
        return joined;
    }
}
