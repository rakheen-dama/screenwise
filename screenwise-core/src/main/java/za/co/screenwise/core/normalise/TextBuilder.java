package za.co.screenwise.core.normalise;

import java.util.Arrays;

/** Parallel int arrays that grow: code points and the original span of each. */
final class TextBuilder {

    private int[] codePoints;
    private int[] starts;
    private int[] ends;
    private int size;

    TextBuilder(int capacity) {
        codePoints = new int[capacity];
        starts = new int[capacity];
        ends = new int[capacity];
    }

    void add(int codePoint, int start, int end) {
        if (size == codePoints.length) {
            int capacity = Math.max(8, size * 2);
            codePoints = Arrays.copyOf(codePoints, capacity);
            starts = Arrays.copyOf(starts, capacity);
            ends = Arrays.copyOf(ends, capacity);
        }
        codePoints[size] = codePoint;
        starts[size] = start;
        ends[size] = end;
        size++;
    }

    /** Copies the code point at {@code index} of {@code from} with its span. */
    void add(NormalisedText from, int index) {
        add(from.codePointAt(index), from.originalStart(index), from.originalEnd(index));
    }

    int size() {
        return size;
    }

    /** True when the code points built so far are exactly those of {@code text}. */
    boolean sameCodePointsAs(NormalisedText text) {
        return size == text.length() && Arrays.equals(codePoints, 0, size, text.codePoints(), 0, size);
    }

    NormalisedText toText(int steps) {
        return new NormalisedText(
                Arrays.copyOf(codePoints, size), Arrays.copyOf(starts, size), Arrays.copyOf(ends, size), steps);
    }
}
