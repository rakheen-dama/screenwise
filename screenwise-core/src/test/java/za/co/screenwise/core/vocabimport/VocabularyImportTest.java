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

class VocabularyImportTest {

    @TempDir
    Path work;

    private Path geoNamesSample() throws IOException {
        return Samples.zip(work.resolve("ZA.zip"), Map.of("ZA.txt", Samples.resource("geonames/ZA.txt")));
    }

    @Test
    void aLexiconCollisionIsLeftOutAndLoggedByEntryIdNeverByToken() throws IOException {
        Path out = work.resolve("out");

        List<String> log = VocabularyImport.run(
                new GeoNamesSource(),
                Samples.inputs(GeoNamesSource.PIN, geoNamesSample()),
                Samples.syntheticLexicon(),
                out);

        assertThat(log)
                .containsExactly(
                        "wrote places-za-geonames.txt: 9 tokens",
                        "  benign-vocab/places-za-geonames.txt: left out 1 token(s) that are lexicon spellings"
                                + " (1 x token is also the term of this lexicon entry); entries LEX-zz-0001");
        assertThat(String.join("\n", log)).doesNotContainIgnoringCase("zzbadword");
        assertThat(Files.readString(out.resolve(GeoNamesSource.FILE), StandardCharsets.UTF_8))
                .doesNotContainIgnoringCase("zzbadword")
                .contains("\nfarm\n");
    }

    @Test
    void writesTheDocumentsASourceKeepsBesideItsLists() throws IOException {
        VocabularySource withLicence = new FixedSource(
                new VocabularySource.Derived(List.of(file("club")), Map.of("LICENCE-zz-sample.md", "licence text\n")));

        VocabularyImport.run(withLicence, Samples.inputs("zz", work), Samples.syntheticLexicon(), work.resolve("out"));

        assertThat(work.resolve("out/LICENCE-zz-sample.md")).hasContent("licence text");
    }

    @Test
    void refusesToWriteAFileThatWouldHaveNoTokensLeft() {
        VocabularySource onlyATerm = new FixedSource(new VocabularySource.Derived(List.of(file("zzmild"))));

        assertThatThrownBy(() -> VocabularyImport.run(
                        onlyATerm, Samples.inputs("zz", work), Samples.syntheticLexicon(), work.resolve("out")))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("words-zz-sample.txt")
                .hasMessageNotContaining("zzmild");
        assertThat(work.resolve("out/words-zz-sample.txt")).doesNotExist();
    }

    @Test
    void refusesADocumentNameThatIsNotALicenceBesideTheLists() {
        assertThatThrownBy(() -> new VocabularySource.Derived(List.of(), Map.of("../lexicon/x.md", "")))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private static VocabularyFile file(String... tokens) {
        return new VocabularyFile(
                "words-zz-sample.txt",
                VocabularyKind.WORD,
                List.of("en"),
                "synthetic",
                "CC0",
                List.of(),
                List.of(tokens));
    }

    private record FixedSource(Derived derived) implements VocabularySource {

        @Override
        public String id() {
            return "fixed";
        }

        @Override
        public List<String> pins() {
            return List.of("zz");
        }

        @Override
        public Derived derive(Inputs inputs) {
            return derived;
        }
    }
}
