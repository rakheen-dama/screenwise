package za.co.screenwise.core.data;

import java.util.regex.Pattern;

/**
 * The closed shape of a language tag that may be printed: a two- or three-letter code with an
 * optional region ({@code zu}, {@code nso}, {@code en-ZA}), or a named variety with no code
 * ({@code tsotsitaal}, {@code fanagalo}). It leaves no room for free text, so a term typed where a
 * language belongs cannot reach a message or a report. Used inside lexicon ids and as the language
 * keys of golden-set reports.
 *
 * <p>One value of this shape is deliberate rather than a code: {@link #ALL}.
 */
public final class LanguageTag {

    /**
     * The language of a universal lexicon entry: a term blocked whatever language the text is in,
     * even where its spelling is an ordinary word in one of them. It stands alone in an entry's
     * languages, and among the curated lexicon files only {@code all.csv} uses it; the synthetic
     * examples may too (data/lexicon/README.md).
     */
    public static final String ALL = "all";

    /** The shape as a regular-expression fragment, for embedding in larger patterns. */
    public static final String SHAPE = "(?:[a-z]{2,3}(?:-[A-Z]{2})?|tsotsitaal|fanagalo)";

    private static final Pattern PATTERN = Pattern.compile(SHAPE);
    private static final int MAX_LENGTH = 16;

    private LanguageTag() {}

    /** Returns true when {@code tag} has the printable shape. */
    public static boolean isPrintable(String tag) {
        return tag.length() <= MAX_LENGTH && PATTERN.matcher(tag).matches();
    }
}
