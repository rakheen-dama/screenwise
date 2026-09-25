package za.co.screenwise.core.vocab;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import org.junit.jupiter.api.Test;
import za.co.screenwise.core.data.BenignVocabulary;
import za.co.screenwise.core.data.VocabularyKind;
import za.co.screenwise.core.normalise.DefaultNormaliser;
import za.co.screenwise.core.normalise.Normaliser;

class VocabularyIndexTest {

    private static final Normaliser NORMALISER = new DefaultNormaliser();

    private static final VocabularyIndex INDEX = VocabularyIndex.build(
            List.of(
                    new BenignVocabulary(
                            VocabularyKind.WORD, List.of("en"), "synthetic", "n/a", List.of("stokvel", "club")),
                    new BenignVocabulary(VocabularyKind.WORD, List.of("en"), "synthetic", "n/a", List.of("riverbank"))),
            NORMALISER);

    private static Coverage coverage(String input) {
        return INDEX.coverage(NORMALISER.normalise(input).getFirst());
    }

    @Test
    void allKnownWordsGiveFullCoverageAcrossFiles() {
        assertThat(coverage("Riverbank Stokvel, CLUB")).isEqualTo(new Coverage(3, 3));
        assertThat(coverage("Riverbank Stokvel, CLUB").ratio()).isEqualTo(1.0);
    }

    @Test
    void unknownWordsLowerCoverage() {
        assertThat(coverage("qwxv plonk").ratio()).isEqualTo(0.0);
        assertThat(coverage("stokvel qwxv plonk club")).isEqualTo(new Coverage(4, 2));
        assertThat(coverage("stokvel qwxv plonk club").ratio()).isEqualTo(0.5);
    }

    @Test
    void textWithoutWordsHasNoCoverage() {
        assertThat(coverage("")).isEqualTo(new Coverage(0, 0));
        assertThat(coverage("!!! ...").ratio()).isEqualTo(0.0);
    }

    @Test
    void coverageRejectsImpossibleCounts() {
        assertThatThrownBy(() -> new Coverage(-1, 0)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new Coverage(1, 2)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new Coverage(1, -1)).isInstanceOf(IllegalArgumentException.class);
    }
}
