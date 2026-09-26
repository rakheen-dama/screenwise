package za.co.screenwise.core.normalise;

/**
 * One normalised candidate: its code points, for each code point the span of original code points
 * it came from, and the lossy {@linkplain Step steps} that derived it. A normalisation step may
 * turn one original code point into several (a ligature) or several into one (a letter and its
 * combining mark, a collapsed run), so a span is a range.
 *
 * <p>Immutable. Indexes are code-point indexes, never {@code char} indexes.
 */
public final class NormalisedText {

    private final String text;
    private final int[] codePoints;
    private final int[] originalStarts;
    private final int[] originalEnds;
    private final int steps;

    /**
     * Arrays are taken over without copying; callers in this package hand over arrays they never
     * touch again. The offset arrays may be shared between candidates of the same input.
     *
     * @param steps the {@link Step#bit()} mask of the steps that derived this candidate; 0 for the primary
     */
    NormalisedText(int[] codePoints, int[] originalStarts, int[] originalEnds, int steps) {
        if (codePoints.length != originalStarts.length || codePoints.length != originalEnds.length) {
            throw new IllegalArgumentException("code points and offsets must have the same length");
        }
        this.text = new String(codePoints, 0, codePoints.length);
        this.codePoints = codePoints;
        this.originalStarts = originalStarts;
        this.originalEnds = originalEnds;
        this.steps = steps;
    }

    NormalisedText(int[] codePoints, int[] originalStarts, int[] originalEnds) {
        this(codePoints, originalStarts, originalEnds, 0);
    }

    /** The candidate as a string. */
    public String text() {
        return text;
    }

    /** Number of code points. */
    public int length() {
        return codePoints.length;
    }

    /** The code point at {@code index}. */
    public int codePointAt(int index) {
        return codePoints[index];
    }

    /** Index of the first original code point that produced the code point at {@code index}. */
    public int originalStart(int index) {
        return originalStarts[index];
    }

    /** Index just past the last original code point that produced the code point at {@code index}. */
    public int originalEnd(int index) {
        return originalEnds[index];
    }

    /** True for the primary candidate: no lossy step derived it. */
    public boolean isPrimary() {
        return steps == 0;
    }

    /** True when {@code step} took part in deriving this candidate. */
    public boolean derivedBy(Step step) {
        return (steps & step.bit()) != 0;
    }

    int steps() {
        return steps;
    }

    int[] codePoints() {
        return codePoints;
    }

    int[] originalStarts() {
        return originalStarts;
    }

    int[] originalEnds() {
        return originalEnds;
    }

    /** Leaves the text out: it is screened input. */
    @Override
    public String toString() {
        return "NormalisedText[" + codePoints.length + " code points]";
    }
}
