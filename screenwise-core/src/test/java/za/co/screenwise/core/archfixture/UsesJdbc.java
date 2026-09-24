package za.co.screenwise.core.archfixture;

import java.sql.Connection;

/** Breaks the pure-Java rule on purpose. Its package also has no package-info.java, on purpose. */
public final class UsesJdbc {

    private UsesJdbc() {}

    public static boolean isOpen(Connection connection) throws java.sql.SQLException {
        return !connection.isClosed();
    }
}
