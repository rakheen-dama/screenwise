package za.co.screenwise.core.taxonomy;

import static org.assertj.core.api.Assertions.assertThat;

import net.jqwik.api.ForAll;
import net.jqwik.api.Property;

/** {@link Severity#isAtLeast} is a total order, whatever the severities. */
class SeverityPropertiesTest {

    @Property
    void isReflexive(@ForAll Severity a) {
        assertThat(a.isAtLeast(a)).isTrue();
    }

    @Property
    void isTotal(@ForAll Severity a, @ForAll Severity b) {
        assertThat(a.isAtLeast(b) || b.isAtLeast(a)).isTrue();
    }

    @Property
    void isAntisymmetric(@ForAll Severity a, @ForAll Severity b) {
        if (a.isAtLeast(b) && b.isAtLeast(a)) {
            assertThat(a).isEqualTo(b);
        }
    }

    @Property
    void isTransitive(@ForAll Severity a, @ForAll Severity b, @ForAll Severity c) {
        if (a.isAtLeast(b) && b.isAtLeast(c)) {
            assertThat(a.isAtLeast(c)).isTrue();
        }
    }
}
