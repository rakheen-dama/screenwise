package za.co.screenwise.core.vocabimport;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import za.co.screenwise.core.data.VocabularyKind;
import za.co.screenwise.core.testsupport.DataDirectory;

class LexiconCollisionsTest {

    private static final String SYNTHETIC_LEXICON = "examples/lexicon-synthetic.csv";

    private static LexiconCollisions synthetic() throws IOException {
        return LexiconCollisions.of(Map.of(
                SYNTHETIC_LEXICON,
                Files.readString(DataDirectory.find().resolve(SYNTHETIC_LEXICON), StandardCharsets.UTF_8)));
    }

    private static VocabularyFile file(String... tokens) {
        return new VocabularyFile(
                "words-zz-sample.txt",
                VocabularyKind.WORD,
                List.of("en"),
                "synthetic source",
                "CC0",
                List.of("url: https://example.org/sample"),
                List.of(tokens));
    }

    @Test
    void leavesOutALexiconTermAndReportsItsEntryIdNeverTheToken() throws IOException {
        LexiconCollisions.Screened screened = synthetic().screen(file("riverbank", "zzbadword", "stokvel"));

        assertThat(screened.kept().tokens()).containsExactly("riverbank", "stokvel");
        assertThat(screened.leftOut())
                .containsExactly(
                        new LexiconCollisions.Collision("LEX-zz-0001", "token is also the term of this lexicon entry"));
        assertThat(screened.report()).contains("LEX-zz-0001").doesNotContain("zzbadword");
        assertThat(screened.kept().render()).doesNotContain("zzbadword");
    }

    @Test
    void leavesOutVariantsUniversalTermsAndSpellingsThatDifferOnlyByMarks() throws IOException {
        LexiconCollisions.Screened screened = synthetic().screen(file("zzbadwerd", "zzeverywhere", "zzmark", "club"));

        assertThat(screened.kept().tokens()).containsExactly("club");
        assertThat(screened.leftOut())
                .extracting(LexiconCollisions.Collision::entryId)
                .containsExactlyInAnyOrder("LEX-zz-0001", "LEX-all-0001", "LEX-zz-0005");
        assertThat(screened.tokensLeftOut()).isEqualTo(3);
        assertThat(screened.report())
                .isEqualTo("benign-vocab/words-zz-sample.txt: left out 3 token(s) that are lexicon spellings"
                        + " (1 x token is also a variant of this lexicon entry;"
                        + " 1 x token is also the term of this lexicon entry once marks are dropped;"
                        + " 1 x token is also the term of this universal lexicon entry; expected, the term is blocked"
                        + " in every language); entries LEX-all-0001, LEX-zz-0001, LEX-zz-0005")
                .doesNotContain("zzbadwerd", "zzeverywhere", "zzmark");
    }

    @Test
    void keepsEveryTokenWhenNothingCollides() throws IOException {
        LexiconCollisions.Screened screened = synthetic().screen(file("club", "riverbank"));

        assertThat(screened.kept()).isEqualTo(file("club", "riverbank"));
        assertThat(screened.leftOut()).isEmpty();
        assertThat(screened.report()).isEqualTo("benign-vocab/words-zz-sample.txt: no lexicon spellings left out");
    }

    @Test
    void refusesToScreenAgainstALexiconWithProblemsSinceItsEntriesWouldBeMissed() {
        LexiconCollisions broken = LexiconCollisions.of(Map.of("lexicon/zz.csv", "id,term\nLEX-zz-0001,zzbadword\n"));

        assertThatThrownBy(() -> broken.screen(file("club")))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("lexicon/zz.csv")
                .hasMessageNotContaining("zzbadword");
    }

    @Test
    void readsEveryLexiconFileOfADataDirectory(@TempDir Path data) throws IOException {
        Files.createDirectories(data.resolve("lexicon"));
        // The header and the zzmild row only: a language file may not hold the universal row.
        List<String> rows = Files.readAllLines(DataDirectory.find().resolve(SYNTHETIC_LEXICON));
        Files.write(
                data.resolve("lexicon/zz.csv"),
                rows.stream()
                        .filter(row -> row.startsWith("id,") || row.startsWith("LEX-zz-0003,"))
                        .toList());
        Files.writeString(data.resolve("lexicon/README.md"), "not a lexicon file");

        LexiconCollisions.Screened screened = LexiconCollisions.read(data).screen(file("zzmild", "club"));

        assertThat(screened.kept().tokens()).containsExactly("club");
        assertThat(screened.leftOut())
                .extracting(LexiconCollisions.Collision::entryId)
                .containsExactly("LEX-zz-0003");
    }
}
