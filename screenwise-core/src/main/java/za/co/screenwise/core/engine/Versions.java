package za.co.screenwise.core.engine;

/**
 * The versions of everything that shaped a decision. Stored with every decision and part of the
 * decision-cache key, so a change to any of them invalidates cached answers.
 *
 * @param lexicon active lexicon version, from 1
 * @param model active model version; a fixed name such as {@code none} while there is no model
 * @param policy version of the policy profile that decided, from 1
 */
public record Versions(long lexicon, String model, long policy) {

    /**
     * Validates the components.
     *
     * @throws NullPointerException if {@code model} is null
     * @throws IllegalArgumentException if a number is below 1 or {@code model} is blank
     */
    public Versions {
        if (lexicon < 1) {
            throw new IllegalArgumentException("lexicon version must be at least 1");
        }
        Checks.nonBlank(model, "model");
        if (policy < 1) {
            throw new IllegalArgumentException("policy version must be at least 1");
        }
    }
}
