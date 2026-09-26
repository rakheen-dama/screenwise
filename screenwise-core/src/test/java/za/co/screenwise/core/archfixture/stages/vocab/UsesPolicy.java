package za.co.screenwise.core.archfixture.stages.vocab;

import za.co.screenwise.core.policy.PolicyInput;

/** A stage that reaches into the policy package: breaks the signals-not-verdicts rule on purpose. */
public final class UsesPolicy {

    private UsesPolicy() {}

    public static int signals(PolicyInput input) {
        return input.signals().size();
    }
}
