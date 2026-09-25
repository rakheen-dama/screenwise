package za.co.screenwise.core.archfixture.cycle.a;

import za.co.screenwise.core.archfixture.cycle.b.Pong;

/** With {@link Pong}, breaks the no-cycles rule on purpose. */
public final class Ping {

    private Ping() {}

    public static int depth(Pong pong) {
        return pong.hashCode();
    }
}
