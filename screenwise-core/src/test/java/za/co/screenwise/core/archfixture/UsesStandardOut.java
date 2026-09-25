package za.co.screenwise.core.archfixture;

/** Breaks the no-standard-streams rule on purpose. */
public final class UsesStandardOut {

    private UsesStandardOut() {}

    public static void print(String message) {
        System.out.println(message);
    }
}
