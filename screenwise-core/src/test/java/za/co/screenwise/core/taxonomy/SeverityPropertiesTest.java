package za.co.screenwise.core.taxonomy;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/**
 * {@link Severity#isAtLeast} is a total order. There are five severities, so each law is checked for
 * every combination rather than a sample.
 */
class SeverityPropertiesTest {

    private static final Severity[] ALL = Severity.values();

    @Test
    void isReflexive() {
        for (Severity a : ALL) {
            assertThat(a.isAtLeast(a)).as("%s >= %s", a, a).isTrue();
        }
    }

    @Test
    void isTotal() {
        for (Severity a : ALL) {
            for (Severity b : ALL) {
                assertThat(a.isAtLeast(b) || b.isAtLeast(a))
                        .as("%s and %s", a, b)
                        .isTrue();
            }
        }
    }

    @Test
    void isAntisymmetric() {
        for (Severity a : ALL) {
            for (Severity b : ALL) {
                if (a.isAtLeast(b) && b.isAtLeast(a)) {
                    assertThat(a).as("%s <= %s <= %s", a, b, a).isEqualTo(b);
                }
            }
        }
    }

    @Test
    void isTransitive() {
        for (Severity a : ALL) {
            for (Severity b : ALL) {
                for (Severity c : ALL) {
                    if (a.isAtLeast(b) && b.isAtLeast(c)) {
                        assertThat(a.isAtLeast(c)).as("%s >= %s >= %s", a, b, c).isTrue();
                    }
                }
            }
        }
    }
}
