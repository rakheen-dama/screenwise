package za.co.screenwise.core.policy;

import java.util.List;
import java.util.Objects;
import za.co.screenwise.core.engine.Signal;
import za.co.screenwise.core.vocab.Coverage;

/**
 * Everything a policy profile decides from. New inputs, such as a verified-owner claim, are added
 * as components.
 *
 * @param signals every signal the engine produced, in any order; copied
 * @param coverage benign-vocabulary coverage of the primary candidate
 */
public record PolicyInput(List<Signal> signals, Coverage coverage) {

    public PolicyInput {
        signals = List.copyOf(signals);
        Objects.requireNonNull(coverage, "coverage");
    }
}
