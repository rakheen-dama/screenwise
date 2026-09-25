package za.co.screenwise.core;

import java.util.List;
import za.co.screenwise.core.engine.Signal;
import za.co.screenwise.core.normalise.NormalisedText;

/**
 * Extension point for similarity to past human decisions (Phase 3, docs/design/04-tier1-pipeline.md,
 * section 5.4). Implementations read an in-memory mirror of the hot exemplars; they never wait on
 * the database.
 */
@FunctionalInterface
public interface ExemplarSimilarity {

    /** No exemplars: finds nothing. */
    ExemplarSimilarity NONE = candidates -> List.of();

    /** Signals for exemplars close to the candidates, primary first; empty when none is close. */
    List<Signal> similar(List<NormalisedText> candidates);
}
