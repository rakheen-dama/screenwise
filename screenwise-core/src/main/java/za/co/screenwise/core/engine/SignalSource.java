package za.co.screenwise.core.engine;

/**
 * Which Tier 1 stage produced a {@link Signal}. Stored with every decision so that errors can be
 * traced to the stage that caused them. Constant names are stored: rename none of them.
 *
 * <p>Benign-vocabulary coverage is deliberately absent: it has no category, so it is not a signal
 * but the engine's uncertainty measure, carried separately (T-010).
 *
 * <p>See docs/design/02-architecture.md and 04-tier1-pipeline.md.
 */
public enum SignalSource {
    /** Deterministic restricted-name list. */
    RESTRICTED_NAME,
    /** Exact lexicon match on a normalised candidate. */
    LEXICON,
    /** Bounded edit-distance lexicon match; policy rule 2 treats it like {@link #LEXICON}. */
    LEXICON_FUZZY,
    /** Local classifier (Phase 3). */
    MODEL,
    /** Similarity to past human decisions (Phase 3). */
    SIMILARITY
}
