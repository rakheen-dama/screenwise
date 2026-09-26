package za.co.screenwise.core.normalise;

/**
 * Collapses stretched spellings: a run of three or more of the same letter becomes one, so
 * {@code zzbaaadword} reads {@code zzbadword} while a double letter ({@code zz}, Afrikaans
 * {@code ee} and {@code oo}) survives. Digits never collapse: {@code 2000} is a number.
 */
final class Repeats {

    private static final int RUN = 3;

    private Repeats() {}

    /** The collapsed candidate, or {@code text} itself when it has no run to collapse. */
    static NormalisedText collapse(NormalisedText text) {
        if (!hasRun(text)) {
            return text;
        }
        TextBuilder out = new TextBuilder(text.length());
        int i = 0;
        while (i < text.length()) {
            int codePoint = text.codePointAt(i);
            int end = i + 1;
            while (end < text.length() && text.codePointAt(end) == codePoint) {
                end++;
            }
            if (end - i >= RUN && Character.isLetter(codePoint)) {
                out.add(codePoint, text.originalStart(i), text.originalEnd(end - 1));
            } else {
                for (int j = i; j < end; j++) {
                    out.add(text, j);
                }
            }
            i = end;
        }
        return out.toText(text.steps() | Step.REPEATS.bit());
    }

    private static boolean hasRun(NormalisedText text) {
        int run = 1;
        for (int i = 1; i < text.length(); i++) {
            run = text.codePointAt(i) == text.codePointAt(i - 1) ? run + 1 : 1;
            if (run == RUN && Character.isLetter(text.codePointAt(i))) {
                return true;
            }
        }
        return false;
    }
}
