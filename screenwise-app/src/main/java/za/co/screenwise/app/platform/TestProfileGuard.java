package za.co.screenwise.app.platform;

import java.util.Arrays;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

/**
 * Stops start-up when the {@code e2e} profile is active anywhere but the prof-test stack. That
 * profile carries static API tokens, console passwords and the fake deep-review provider, all
 * committed to the repository, so switching it on elsewhere would open the service to anyone who
 * has read the repo. It needs {@code SCREENWISE_STACK=prof-test}, which only
 * docker-compose.test.yml sets, and it must be the only active profile.
 *
 * <p>A singleton that fails in its constructor, so the context never finishes and the web server
 * never takes a request. The import command, which starts its own small context, runs
 * {@link #check} as soon as its environment is ready (T-031).
 */
@Component
public final class TestProfileGuard {

    static final String PROFILE = "e2e";
    static final String MARKER = "SCREENWISE_STACK";
    static final String STACK = "prof-test";

    TestProfileGuard(Environment environment) {
        check(environment);
    }

    /** The {@code e2e} profile is active where it must not be; the message names no secret. */
    public static final class Violation extends IllegalStateException {

        private static final long serialVersionUID = 1L;

        public Violation(String message) {
            super(message);
        }
    }

    /**
     * Throws unless the {@code e2e} profile is inactive, or active alone on the prof-test stack.
     *
     * @throws Violation otherwise
     */
    public static void check(Environment environment) {
        if (!environment.matchesProfiles(PROFILE)) {
            return;
        }
        if (!STACK.equals(environment.getProperty(MARKER))) {
            throw new Violation(
                    "the e2e profile is active outside the prof-test stack (" + MARKER + " is not " + STACK + ")");
        }
        if (Arrays.stream(environment.getActiveProfiles()).anyMatch(profile -> !profile.equals(PROFILE))) {
            throw new Violation("the e2e profile must not be combined with other profiles");
        }
    }
}
