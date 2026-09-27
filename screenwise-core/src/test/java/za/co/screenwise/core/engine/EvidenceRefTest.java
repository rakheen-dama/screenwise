package za.co.screenwise.core.engine;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;

import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class EvidenceRefTest {

    @Test
    void keepsTheId() {
        assertThat(new EvidenceRef("LEX-zz-0001").id()).isEqualTo("LEX-zz-0001");
        assertThat(new EvidenceRef("LEX-zz-0001").span()).isEmpty();
    }

    @Test
    void keepsTheSpanOfTheOriginalTextThatFired() {
        EvidenceRef ref = new EvidenceRef("LEX-zz-0001", 4, 13);

        assertThat(ref.span()).contains(new EvidenceRef.Span(4, 13));
        assertThat(ref).isEqualTo(new EvidenceRef("LEX-zz-0001", Optional.of(new EvidenceRef.Span(4, 13))));
        assertThat(ref).isNotEqualTo(new EvidenceRef("LEX-zz-0001"));
    }

    @ParameterizedTest
    @CsvSource({"-1, 3", "3, 3", "4, 3"})
    void rejectsASpanThatIsNegativeOrEmpty(int start, int end) {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> new EvidenceRef.Span(start, end))
                .withMessageContaining("span");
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
