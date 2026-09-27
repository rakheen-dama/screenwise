package za.co.screenwise.core.match;

import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import za.co.screenwise.core.testsupport.SyntheticTokens;

class LexiconMatchTest {

    @ParameterizedTest
    @CsvSource({"-1, 3, 1.0", "3, 3, 1.0", "0, 3, 1.5", "0, 3, -0.1"})
    void rejectsAnEmptySpanOrAScoreOutsideTheUnitInterval(int start, int end, double score) {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> new LexiconMatch(SyntheticTokens.badword(), start, end, score));
    }
}
