package za.co.screenwise.core.policy;

import java.util.List;
import java.util.Objects;
import java.util.Set;
import za.co.screenwise.core.engine.Signal;
import za.co.screenwise.core.vocab.Coverage;

/**
 * Everything a policy profile decides from.
 *
 * @param signals every signal the engine produced, in any order; copied
 * @param coverage benign-vocabulary coverage of the primary candidate
 * @param verifiedOwnerClaims restricted-name ids the client claims verified ownership of; rule 1
 *     honours a claim only when the profile's {@link PolicyProfile#verifiedOwners()} also names the
 *     id. Copied. How a client sends a claim is the API's concern (T-033)
 */
public record PolicyInput(List<Signal> signals, Coverage coverage, Set<String> verifiedOwnerClaims) {

    /**
     * Validates the components.
     *
     * @throws IllegalArgumentException if a claim is blank
     */
    public PolicyInput {
        signals = List.copyOf(Objects.requireNonNull(signals, "signals"));
        Objects.requireNonNull(coverage, "coverage");
        verifiedOwnerClaims = Set.copyOf(Objects.requireNonNull(verifiedOwnerClaims, "verifiedOwnerClaims"));
        for (String claim : verifiedOwnerClaims) {
            if (claim.isBlank()) {
                throw new IllegalArgumentException("verifiedOwnerClaims must not contain a blank id");
            }
        }
    }

    /** An input without owner claims. */
    public PolicyInput(List<Signal> signals, Coverage coverage) {
        this(signals, coverage, Set.of());
    }
}
