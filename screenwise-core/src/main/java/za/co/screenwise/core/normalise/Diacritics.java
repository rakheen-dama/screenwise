package za.co.screenwise.core.normalise;

import java.text.Normalizer;
import org.jspecify.annotations.Nullable;

/**
 * Drops the combining marks of Latin letters: Tshivenda, Sepedi and Afrikaans marks are used and
 * dropped inconsistently, so {@code ṱ} also reads as {@code t}. Only Latin bases strip; a mark on
 * an Arabic or Indic letter carries meaning of its own and stays. Letters without a decomposition
 * ({@code ø đ æ}) stay as they are.
 */
final class Diacritics {

    private Diacritics() {}

    /** {@code text} without Latin diacritics, or {@code text} itself when it has none. */
    static NormalisedText strip(NormalisedText text) {
        @Nullable TextBuilder out = null;
        boolean latinBase = false;
        for (int i = 0; i < text.length(); i++) {
            int codePoint = text.codePointAt(i);
            if (codePoint < 0x80) {
                latinBase = true;
                if (out != null) {
                    out.add(text, i);
                }
                continue;
            }
            if (Character.getType(codePoint) == Character.NON_SPACING_MARK) {
                if (latinBase) {
                    out = started(out, text, i);
                } else if (out != null) {
                    out.add(text, i);
                }
                continue;
            }
            String decomposed = Normalizer.normalize(new String(Character.toChars(codePoint)), Normalizer.Form.NFD);
            int base = decomposed.codePointAt(0);
            latinBase = isLatin(base);
            if (!latinBase || decomposed.codePointCount(0, decomposed.length()) == 1) {
                if (out != null) {
                    out.add(text, i);
                }
                continue;
            }
            out = started(out, text, i);
            String stripped = Normalizer.normalize(withoutMarks(decomposed), Normalizer.Form.NFC);
            for (int at = 0; at < stripped.length(); ) {
                int kept = stripped.codePointAt(at);
                out.add(kept, text.originalStart(i), text.originalEnd(i));
                at += Character.charCount(kept);
            }
        }
        return out == null ? text : out.toText(text.steps() | Step.DIACRITICS.bit());
    }

    static boolean isLatin(int codePoint) {
        return codePoint < 0x250 || (codePoint >= 0x1E00 && codePoint <= 0x1EFF);
    }

    /** Starts the output with the code points before {@code index}, once a change is certain. */
    private static TextBuilder started(@Nullable TextBuilder out, NormalisedText text, int index) {
        if (out != null) {
            return out;
        }
        TextBuilder builder = new TextBuilder(text.length());
        for (int j = 0; j < index; j++) {
            builder.add(text, j);
        }
        return builder;
    }

    private static String withoutMarks(String decomposed) {
        StringBuilder kept = new StringBuilder(decomposed.length());
        for (int at = 0; at < decomposed.length(); ) {
            int codePoint = decomposed.codePointAt(at);
            if (Character.getType(codePoint) != Character.NON_SPACING_MARK) {
                kept.appendCodePoint(codePoint);
            }
            at += Character.charCount(codePoint);
        }
        return kept.toString();
    }
}
