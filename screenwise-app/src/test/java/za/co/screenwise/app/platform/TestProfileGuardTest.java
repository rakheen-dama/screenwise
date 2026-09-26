package za.co.screenwise.app.platform;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;

import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

class TestProfileGuardTest {

    private static MockEnvironment environment(String... profiles) {
        MockEnvironment environment = new MockEnvironment();
        environment.setActiveProfiles(profiles);
        return environment;
    }

    @Test
    void withoutTheE2eProfileNothingIsRequired() {
        assertThatCode(() -> new TestProfileGuard(environment())).doesNotThrowAnyException();
        assertThatCode(() -> new TestProfileGuard(environment("prod"))).doesNotThrowAnyException();
    }

    @Test
    void theE2eProfileStartsOnlyOnTheProfTestStack() {
        MockEnvironment profTest = environment("e2e").withProperty("SCREENWISE_STACK", "prof-test");

        assertThatCode(() -> new TestProfileGuard(profTest)).doesNotThrowAnyException();
    }

    @Test
    void theE2eProfileWithoutTheMarkerStopsStartUp() {
        assertThatIllegalStateException()
                .isThrownBy(() -> new TestProfileGuard(environment("e2e")))
                .isInstanceOf(TestProfileGuard.Violation.class)
                .withMessageContaining("outside the prof-test stack");
        assertThatIllegalStateException()
                .isThrownBy(() -> new TestProfileGuard(environment("e2e").withProperty("SCREENWISE_STACK", "staging")));
    }

    @Test
    void theE2eProfileCombinedWithAnotherStopsStartUp() {
        MockEnvironment combined = environment("prod", "e2e").withProperty("SCREENWISE_STACK", "prof-test");

        assertThatIllegalStateException()
                .isThrownBy(() -> new TestProfileGuard(combined))
                .withMessage("the e2e profile must not be combined with other profiles");
    }
}
