package za.co.screenwise.core.taxonomy;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Arrays;
import org.junit.jupiter.api.Test;

class SeverityTest {

    @Test
    void orderRunsFromNoneToSevere() {
        assertThat(Severity.values())
                .containsExactly(Severity.NONE, Severity.LOW, Severity.MEDIUM, Severity.HIGH, Severity.SEVERE);
    }

    @Test
    void namesMatchSection83() {
        assertThat(Arrays.stream(Severity.values()).map(Enum::name))
                .containsExactly("NONE", "LOW", "MEDIUM", "HIGH", "SEVERE");
    }

    @Test
    void isAtLeastComparesByOrder() {
        assertThat(Severity.SEVERE.isAtLeast(Severity.HIGH)).isTrue();
        assertThat(Severity.MEDIUM.isAtLeast(Severity.MEDIUM)).isTrue();
        assertThat(Severity.LOW.isAtLeast(Severity.MEDIUM)).isFalse();
    }
}
