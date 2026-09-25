package za.co.screenwise.core.data;

/** Where in the text a lexicon term may match. See docs/design/04-tier1-pipeline.md, section 5.2. */
public enum MatchMode {
    /** The term is a whole word. */
    WHOLE_WORD,
    /** A word starts with the term. */
    PREFIX,
    /** The term is a root inside a prefixed or suffixed word, as in the Nguni and Sotho-Tswana languages. */
    STEM,
    /** The term may appear anywhere, even across word boundaries. */
    ANYWHERE
}
