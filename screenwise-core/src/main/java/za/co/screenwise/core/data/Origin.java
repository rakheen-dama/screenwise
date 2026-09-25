package za.co.screenwise.core.data;

/** Where a file lives under {@code data/}, which decides the few rules that differ. */
enum Origin {
    /** {@code data/lexicon/}, {@code data/restricted-names/}, {@code data/benign-vocab/} and {@code data/examples/}: every rule applies. */
    CURATED,
    /**
     * {@code data/candidates/}: unreviewed imports. Lexicon ids may carry a source prefix other than
     * LEX, the target group may be empty, every row must be DRAFT, and vocabulary lines may be phrases.
     */
    CANDIDATE
}
