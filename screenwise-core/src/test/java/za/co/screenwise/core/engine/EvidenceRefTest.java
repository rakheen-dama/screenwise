package za.co.screenwise.core.engine;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class EvidenceRefTest {

    @Test
    void keepsTheId() {
        assertThat(new EvidenceRef("LEX-zz-0001").id()).isEqualTo("LEX-zz-0001");
    }

    @Test
    @SuppressWarnings("NullAway") // passes null on purpose to prove the constructor rejects it
    void rejectsNull() {
        assertThatNullPointerException().isThrownBy(() -> new EvidenceRef(null)).withMessageContaining("id");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "\t\n"})
    void rejectsBlank(String id) {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> new EvidenceRef(id))
                .withMessageContaining("id");
    }
}
