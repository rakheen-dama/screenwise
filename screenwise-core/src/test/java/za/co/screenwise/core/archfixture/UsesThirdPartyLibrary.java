package za.co.screenwise.core.archfixture;

/**
 * Breaks the JDK-only rule on purpose, with a library the pure-Java denylist does not name. The
 * reference is fully qualified with no import, so only a bytecode check can see it.
 */
public final class UsesThirdPartyLibrary {

    private UsesThirdPartyLibrary() {}

    public static Object check(String value) {
        return org.assertj.core.api.Assertions.assertThat(value);
    }
}
