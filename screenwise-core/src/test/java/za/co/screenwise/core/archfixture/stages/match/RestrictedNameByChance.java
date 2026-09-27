package za.co.screenwise.core.archfixture.stages.match;

import java.util.concurrent.ThreadLocalRandom;

/** A name matcher that rolls dice: breaks the deterministic-names rule on purpose. */
public final class RestrictedNameByChance {

    private RestrictedNameByChance() {}

    public static boolean matches() {
        return ThreadLocalRandom.current().nextBoolean() || Math.random() > 0.5;
    }
}
