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
    SIMILARITY,
    /**
     * An exact match to a past human decision (Phase 3): the similarity stage found an exemplar whose
     * normalised text is identical, and says so here rather than through a score of 1.0, which
     * floating point cannot promise. The signal carries the category and severity the human
     * assigned; {@link za.co.screenwise.core.taxonomy.Severity#NONE} means they allowed the text.
     * Policy rule 3 follows it.
     */
    PAST_DECISION
}
