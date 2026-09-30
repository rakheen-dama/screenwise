package za.co.screenwise.core.vocabimport;

import java.text.Normalizer;
import java.util.Locale;
import java.util.function.Consumer;
import za.co.screenwise.core.normalise.DefaultNormaliser;
import za.co.screenwise.core.normalise.NormalisedText;
import za.co.screenwise.core.normalise.Normaliser;
import za.co.screenwise.core.normalise.Words;

/**
 * Turns source text (a place name, a sentence, a dictionary word) into vocabulary tokens: the
 * tokens the engine reads in the text ({@link Words#forEachToken} on the primary form), each taken
 * as written, lower-cased with {@link Locale#ROOT}, composed (NFC), with its joiners in their ASCII
 * form. A token is dropped when it holds a digit (numbers are not benign by default, design 5.3), is
 * an emoji or flag, holds anything but word code points and joiners (an invisible character the
 * normaliser skipped), or would not read back as exactly one token, the rule the loader applies to
 * every line.
 */
final class TokenExtractor {

    private static final Normaliser PRIMARY = new DefaultNormaliser(1);

    private TokenExtractor() {}

    /** Reports each token of {@code text} to {@code sink}, in order, duplicates included. */
    static void tokens(String text, Consumer<String> sink) {
        if (text.isBlank()) {
            return;
        }
        NormalisedText primary = PRIMARY.normalise(text).getFirst();
        int[] original = text.codePoints().toArray();
        Words.forEachToken(primary, (start, end) -> {
            if (Words.isEmojiToken(primary, start)) {
                return;
            }
            String token = token(original, primary.originalStart(start), primary.originalEnd(end - 1));
            if (!token.isEmpty()) {
                sink.accept(token);
            }
        });
    }

    /** The token as the vocabulary lists it, or empty when it is not one the vocabulary should list. */
    private static String token(int[] original, int from, int to) {
        StringBuilder token = new StringBuilder();
        for (int i = from; i < to; i++) {
            int codePoint = original[i];
            if (Character.isDigit(codePoint)) {
                return "";
            }
            if (Words.isJoiner(codePoint)) {
                token.appendCodePoint(Words.canonicalJoiner(codePoint));
            } else if (Words.isWordCodePoint(codePoint)) {
                token.appendCodePoint(codePoint);
            } else {
                return "";
            }
        }
        String listed = Normalizer.normalize(token.toString().toLowerCase(Locale.ROOT), Normalizer.Form.NFC);
        return isOneToken(listed) ? listed : "";
    }

    /** The loader's rule for a vocabulary line: lower case already, and exactly one token as input reads. */
    static boolean isOneToken(String token) {
        return !token.isEmpty()
                && token.equals(token.toLowerCase(Locale.ROOT))
                && Words.isSingleToken(PRIMARY.normalise(token).getFirst());
    }
}
