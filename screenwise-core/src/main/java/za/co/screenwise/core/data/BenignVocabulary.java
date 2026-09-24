package za.co.screenwise.core.data;

import java.util.List;
import java.util.Objects;

/**
 * One benign vocabulary file: tokens known to be fine, and where they came from. The format is
 * documented in data/benign-vocab/README.md; {@link BenignVocabularyLoader} enforces its rules.
 *
 * @param kind what the tokens are
 * @param languages BCP 47 tags or lower-case variety names, at least one
 * @param source where the list came from
 * @param licence the licence it is used under
 * @param tokens lower-case tokens in file order, no duplicates
 */
public record BenignVocabulary(
        VocabularyKind kind, List<String> languages, String source, String licence, List<String> tokens) {

    public BenignVocabulary {
        Objects.requireNonNull(kind, "kind");
        languages = List.copyOf(languages);
        Objects.requireNonNull(source, "source");
        Objects.requireNonNull(licence, "licence");
        tokens = List.copyOf(tokens);
    }

    /** Leaves the tokens out: a vocabulary can hold millions. */
    @Override
    public String toString() {
        return "BenignVocabulary[kind=" + kind + ", source=" + source + ", tokens=" + tokens.size() + "]";
    }
}
