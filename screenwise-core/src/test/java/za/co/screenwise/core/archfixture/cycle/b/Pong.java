package za.co.screenwise.core.archfixture.cycle.b;

import za.co.screenwise.core.archfixture.cycle.a.Ping;

/** With {@link Ping}, breaks the no-cycles rule on purpose. */
public final class Pong {

    public int back() {
        return Ping.depth(this);
    }
}
