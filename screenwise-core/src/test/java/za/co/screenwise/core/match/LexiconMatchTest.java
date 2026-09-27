package za.co.screenwise.core.match;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import za.co.screenwise.core.engine.EvidenceRef;
import za.co.screenwise.core.engine.SignalSource;
import za.co.screenwise.core.testsupport.SyntheticTokens;

class LexiconMatchTest {

    @ParameterizedTest
    @CsvSource({"-1, 3, 1.0", "3, 3, 1.0", "0, 3, 1.5", "0, 3, -0.1"})
    void rejectsAnEmptySpanOrAScoreOutsideTheUnitInterval(int start, int end, double score) {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> new LexiconMatch(SyntheticTokens.badword(), start, end, score));
    }

    @Test
    void rejectsANegativeDistance() {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> new LexiconMatch(SyntheticTokens.badword(), 0, 9, 0.75, -1));
    }

    @Test
    void anExactMatchIsALexiconSignal() {
        LexiconMatch match = new LexiconMatch(SyntheticTokens.badword(), 0, 9, 1.0);

        assertThat(match.distance()).isZero();
        assertThat(match.toSignal().source()).isEqualTo(SignalSource.LEXICON);
        assertThat(match.toSignal().evidence()).isEqualTo(new EvidenceRef("LEX-zz-0001", 0, 9));
    }

    @Test
    void aFuzzyMatchIsAFuzzySignalCarryingItsDistance() {
        LexiconMatch match = new LexiconMatch(SyntheticTokens.badword(), 0, 9, 0.75, 2);

        assertThat(match.toSignal().source()).isEqualTo(SignalSource.LEXICON_FUZZY);
        assertThat(match.toSignal().evidence()).isEqualTo(new EvidenceRef("LEX-zz-0001", 0, 9, 2));
    }

    @Test
    void aNearMissOnABenignWordIsItsOwnFuzzySource() {
        LexiconMatch match = new LexiconMatch(SyntheticTokens.everywhere(), 0, 12, 0.75, 1, true);

        assertThat(match.toSignal().source()).isEqualTo(SignalSource.LEXICON_FUZZY_BENIGN);
        assertThat(match.toSignal().evidence()).isEqualTo(new EvidenceRef("LEX-all-0001", 0, 12, 1));
        assertThat(new LexiconMatch(SyntheticTokens.everywhere(), 0, 12, 0.75, 1).nearBenign())
                .isFalse();
    }

    @Test
    void onlyAFuzzyMatchCanBeNearABenignWord() {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> new LexiconMatch(SyntheticTokens.everywhere(), 0, 12, 1.0, 0, true));
    }
}
