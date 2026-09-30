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
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class HunspellSourceTest {

    private static final HunspellSource.Dictionary PLAIN = new HunspellSource.Dictionary(
            "af",
            "zz_ZA",
            "Synthetic plain dictionary",
            "synthetic fixture, LGPL",
            "hunspell-zz-dic",
            "hunspell-zz-aff",
            "hunspell-zz-readme");

    private static final HunspellSource.Dictionary PACKAGED = HunspellSource.Dictionary.packaged(
            "zu", "yy_ZA", "Synthetic packaged dictionary", "synthetic fixture, GPL", "hunspell-yy");

    @Test
    void importsPlainAndPackagedDictionariesToTheExpectedBytesEveryTime(@TempDir Path work) throws IOException {
        Path dic = Files.write(work.resolve("zz.dic"), Samples.resource("hunspell/zz.dic"));
        Path aff = Files.write(work.resolve("zz.aff"), Samples.resource("hunspell/zz.aff"));
        Path readme = Files.write(work.resolve("README-zz.txt"), Samples.resource("hunspell/README-zz.txt"));
        Path xpi = Samples.zip(
                work.resolve("yy.xpi"),
                Map.of(
                        "dictionaries/yy-ZA.dic", Samples.resource("hunspell/yy.dic"),
                        "dictionaries/yy-ZA.aff", Samples.resource("hunspell/yy.aff"),
                        "README-yy-ZA.txt", Samples.resource("hunspell/README-yy.txt"),
                        "META-INF/mozilla.sf", "signature, not a README".getBytes(StandardCharsets.UTF_8)));
        VocabularySource.Inputs inputs = new VocabularySource.Inputs(
                Map.of(
                        "hunspell-zz-dic", Samples.pin("hunspell-zz-dic", "zz.dic"),
                        "hunspell-zz-aff", Samples.pin("hunspell-zz-aff", "zz.aff"),
                        "hunspell-zz-readme", Samples.pin("hunspell-zz-readme", "README-zz.txt"),
                        "hunspell-yy", Samples.pin("hunspell-yy", "yy.xpi")),
                Map.of(
                        "hunspell-zz-dic",
                        dic,
                        "hunspell-zz-aff",
                        aff,
                        "hunspell-zz-readme",
                        readme,
                        "hunspell-yy",
                        xpi));

        List<Map<String, byte[]>> runs =
                Samples.importTwice(new HunspellSource(List.of(PLAIN, PACKAGED)), inputs, work);

        assertThat(runs.get(0))
                .containsOnlyKeys(
                        "words-af-hunspell.txt",
                        "words-zu-hunspell.txt",
                        "LICENCE-zz_ZA-hunspell.md",
                        "LICENCE-yy_ZA-hunspell.md");
        for (String name : List.of("words-af-hunspell.txt", "words-zu-hunspell.txt")) {
            assertThat(new String(runs.get(0).get(name), StandardCharsets.UTF_8))
                    .as(name)
                    .isEqualTo(Samples.text("hunspell/" + name));
        }
        assertThat(runs.get(0).get("LICENCE-zz_ZA-hunspell.md")).isEqualTo(Samples.resource("hunspell/README-zz.txt"));
        assertThat(runs.get(0).get("LICENCE-yy_ZA-hunspell.md")).isEqualTo(Samples.resource("hunspell/README-yy.txt"));
        for (String name : runs.get(0).keySet()) {
            assertThat(runs.get(1).get(name)).as(name).isEqualTo(runs.get(0).get(name));
        }
    }

    @ParameterizedTest
    @CsvSource(
            delimiter = '|',
            value = {
                "stokvel/AB|stokvel",
                "werk\\/tyd/A|werk/tyd",
                "kerk\tpo:noun|kerk",
                "i-Activia Park/NOT|i-Activia Park",
                "100693|''",
                "plain|plain"
            })
    void takesTheWordBeforeTheFlagsOrTheMorphology(String line, String stem) {
        assertThat(HunspellSource.stem(line)).isEqualTo(stem);
    }

    @ParameterizedTest
    @CsvSource({
        "SET UTF-8,UTF-8",
        "SET ISO8859-1,ISO-8859-1",
        "SET ISO8859-15,ISO-8859-15",
        "SET ISO-8859-1,ISO-8859-1",
        "TRY abc,ISO-8859-1"
    })
    void readsTheEncodingFromTheSetLine(String aff, String charset) {
        assertThat(HunspellSource.charset("# comment\n" + aff + "\n").name()).isEqualTo(charset);
    }

    @Test
    void refusesAnEncodingTheJdkDoesNotKnow() {
        assertThatThrownBy(() -> HunspellSource.charset("SET X-NOT-A-CHARSET\n"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void keepsAReadmeAsUtf8TextAndReadsALatin1OneByteForByte() {
        assertThat(HunspellSource.text("Tšhwane".getBytes(StandardCharsets.UTF_8)))
                .isEqualTo("Tšhwane");
        assertThat(HunspellSource.text("koöperasie".getBytes(StandardCharsets.ISO_8859_1)))
                .isEqualTo("koöperasie");
    }

    @Test
    void everyShippedDictionaryIsFiledUnderAnOfficialLanguageOnce() {
        assertThat(HunspellSource.DICTIONARIES)
                .extracting(HunspellSource.Dictionary::language)
                .doesNotHaveDuplicates()
                .isSubsetOf(Languages.OFFICIAL);
    }
}
