package za.co.screenwise.core;

import java.util.List;
import za.co.screenwise.core.engine.Signal;
import za.co.screenwise.core.normalise.NormalisedText;

/**
 * Extension point for the local classifier (Phase 3, docs/design/02-architecture.md). Implementations
 * are immutable, thread-safe and in-process; they never call the network.
 */
public interface ModelScorer {

    /** No model: scores nothing, and records its version as {@code none}. */
    ModelScorer NONE = new ModelScorer() {
        @Override
        public String version() {
            return "none";
        }

        @Override
        public List<Signal> score(List<NormalisedText> candidates) {
            return List.of();
        }
    };

    /** The model version recorded with every decision, never blank. */
    String version();

    /** Signals for the candidates, primary first; empty when the model finds nothing. */
    List<Signal> score(List<NormalisedText> candidates);
}
