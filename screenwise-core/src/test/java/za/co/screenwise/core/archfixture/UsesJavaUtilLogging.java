package za.co.screenwise.core.archfixture;

import java.util.logging.Logger;

/** Breaks the no-java.util.logging rule on purpose. */
public final class UsesJavaUtilLogging {

    private UsesJavaUtilLogging() {}

    public static Logger logger() {
        return Logger.getLogger(UsesJavaUtilLogging.class.getName());
    }
}
