package za.co.screenwise.core.vocabimport;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.StringReader;
import java.util.List;
import org.junit.jupiter.api.Test;
import za.co.screenwise.core.data.BenignVocabularyLoader;
import za.co.screenwise.core.data.VocabularyKind;

class VocabularyFileTest {

    private static VocabularyFile file(List<String> notes, List<String> tokens) {
        return new VocabularyFile(
                "words-zz-sample.txt",
                VocabularyKind.WORD,
                List.of("en", "zu"),
                "synthetic source",
                "CC0, https://example.org/cc0",
                notes,
                tokens);
    }

    @Test
    void rendersTheHeaderTheReadmeAsksForThenTokensSortedAndDeduplicated() {
        VocabularyFile file =
                file(List.of("url: https://example.org/sample.zip"), List.of("stokvel", "club", "stokvel"));

        assertThat(file.render()).isEqualTo("""
                        # kind: WORD
                        # languages: en|zu
                        # source: synthetic source
                        # licence: CC0, https://example.org/cc0
                        # url: https://example.org/sample.zip
                        club
                        stokvel
                        """);
        assertThat(file.tokens()).containsExactly("club", "stokvel");
        assertThat(file.headerLines()).isEqualTo(5);
    }

    @Test
    void theRenderingLoadsWithoutProblems() throws Exception {
        String rendered = file(List.of(), List.of("riverbank", "o'brien")).render();

        assertThat(BenignVocabularyLoader.parse("benign-vocab/words-zz-sample.txt", new StringReader(rendered))
                        .problems())
                .isEmpty();
    }

    @Test
    void refusesATokenTheLoaderWouldRejectWithoutNamingIt() {
        assertThatThrownBy(() -> file(List.of(), List.of("two words")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageNotContaining("two");
    }

    @Test
    void refusesANoteThatWouldBeReadAsAHeaderKey() {
        assertThatThrownBy(() -> file(List.of("licence: another"), List.of("club")))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void refusesHeaderValuesThatSpanLines() {
        assertThatThrownBy(() -> file(List.of("one\ntwo"), List.of("club")))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void refusesAFileNameOutsideTheVocabularyFolderShape() {
        assertThatThrownBy(() -> new VocabularyFile(
                        "../lexicon/x.txt", VocabularyKind.WORD, List.of("en"), "s", "l", List.of(), List.of("club")))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
