package za.co.screenwise.core.normalise;

import com.ibm.icu.text.SpoofChecker;
import org.jspecify.annotations.Nullable;

/**
 * Folds letters from other scripts that read as ASCII letters (ADR 0009), using ICU's confusable
 * data (UTS #39 skeletons) one code point at a time. A non-ASCII letter is replaced only when its
 * skeleton is made of ASCII letters alone, so Cyrillic {@code а} becomes {@code a} and Armenian
 * {@code օ} becomes {@code o}, while a Latin letter whose skeleton merely rewrites its mark
 * ({@code š}, {@code ł}) and a letter whose look-alike is not ASCII ({@code в}, whose skeleton is a
 * small capital) stay as they are. ASCII is never passed to the skeleton, so its identifier rules
 * ({@code 1}, {@code l} and {@code I} to one letter, {@code rn} to {@code m}) never apply.
 *
 * <p>Applied to decomposed text before case folding and again after it: before, so an uppercase
 * look-alike maps to the uppercase letter and case folding finishes the job; after, so a letter
 * that only has a lowercase look-alike still folds. A capital {@code І} folds to {@code l}, as
 * ICU's data says a capital I in running text reads. Negative-squared letters fold by arithmetic,
 * since neither NFKD nor the skeleton covers them.
 */
final class Confusables {

    /** Immutable and thread-safe once built; the data loads on first use. */
    private static final SpoofChecker SPOOF_CHECKER = new SpoofChecker.Builder().build();

    private static final int NEGATIVE_SQUARED_A = 0x1F170;
    private static final int NEGATIVE_SQUARED_Z = 0x1F189;

    private Confusables() {}

    /**
     * Folds every look-alike letter in {@code text}; returns {@code text} itself when there is none.
     *
     * @param lowerCaseTargets true after case folding, so a fold never reintroduces an uppercase letter
     */
    static String fold(String text, boolean lowerCaseTargets) {
        @Nullable StringBuilder folded = null;
        for (int at = 0; at < text.length(); ) {
            int codePoint = text.codePointAt(at);
            String letters = asciiLetters(codePoint);
            if (letters != null) {
                if (folded == null) {
                    folded = new StringBuilder(text.length()).append(text, 0, at);
                }
                for (int i = 0; i < letters.length(); i++) {
                    char letter = letters.charAt(i);
                    folded.append(
                            lowerCaseTargets && letter >= 'A' && letter <= 'Z'
                                    ? (char) (letter + ('a' - 'A'))
                                    : letter);
                }
            } else if (folded != null) {
                folded.appendCodePoint(codePoint);
            }
            at += Character.charCount(codePoint);
        }
        return folded == null ? text : folded.toString();
    }

    /**
     * Skeleton answers for the basic plane, filled on first use. Entries are immutable and the
     * computation is deterministic, so a racy write is harmless; {@link #NONE} stands for "no fold".
     */
    private static final String[] MEMO = new String[0x10000];

    private static final String NONE = "";

    /** The ASCII letters {@code codePoint} reads as, or null when it is not a letter that reads as ASCII. */
    static @Nullable String asciiLetters(int codePoint) {
        if (codePoint < 0x80) {
            return null;
        }
        if (codePoint >= NEGATIVE_SQUARED_A && codePoint <= NEGATIVE_SQUARED_Z) {
            return String.valueOf((char) ('a' + (codePoint - NEGATIVE_SQUARED_A)));
        }
        if (codePoint > 0xFFFF) {
            return skeletonLetters(codePoint);
        }
        String known = MEMO[codePoint];
        if (known == null) {
            String letters = skeletonLetters(codePoint);
            known = letters == null ? NONE : letters;
            MEMO[codePoint] = known;
        }
        return known.isEmpty() ? null : known;
    }

    private static @Nullable String skeletonLetters(int codePoint) {
        if (!Character.isLetter(codePoint)) {
            return null;
        }
        String skeleton = SPOOF_CHECKER.getSkeleton(new String(Character.toChars(codePoint)));
        if (skeleton.isEmpty()) {
            return null;
        }
        for (int i = 0; i < skeleton.length(); i++) {
            char c = skeleton.charAt(i);
            if (!((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z'))) {
                return null;
            }
        }
        return skeleton;
    }
}
