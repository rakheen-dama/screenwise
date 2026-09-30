package za.co.screenwise.core.vocabimport;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import za.co.screenwise.core.testsupport.DataDirectory;

/** The committed {@code scripts/vocab/} files agree with the importers. */
class PinsFileTest {

    private static final Path DATA = DataDirectory.find();
    private static final Path SCRIPTS = DATA.resolveSibling("scripts").resolve("vocab");

    private static Pins committed() throws IOException {
        return Pins.parse(Files.readString(VocabImport.pinsFile(DATA), StandardCharsets.UTF_8));
    }

    @Test
    void everyPinASourceReadsIsCommittedAndEveryCommittedPinIsRead() throws IOException {
        List<String> read = VocabImport.SOURCES.stream()
                .flatMap(source -> source.pins().stream())
                .toList();

        assertThat(read).doesNotHaveDuplicates();
        assertThat(committed().ids()).containsExactlyInAnyOrderElementsOf(read);
    }

    @Test
    void everySourceHasItsOwnImportScript() throws IOException {
        for (VocabularySource source : VocabImport.SOURCES) {
            Path script = SCRIPTS.resolve("import-" + source.id() + ".sh");
            assertThat(script).as(source.id()).isRegularFile().isExecutable();
            assertThat(Files.readString(script, StandardCharsets.UTF_8))
                    .as(source.id())
                    .contains("run.sh\" " + source.id() + " \"$@\"");
        }
    }

    @Test
    void theWikidataPinAsksExactlyTheCommittedQuery() throws IOException {
        String url = committed().get(WikidataNamesSource.PIN).url().toString();
        String prefix = "https://query.wikidata.org/sparql?format=json&query=";

        assertThat(url).startsWith(prefix);
        assertThat(URLDecoder.decode(url.substring(prefix.length()), StandardCharsets.UTF_8))
                .isEqualTo(Files.readString(SCRIPTS.resolve("wikidata-names.rq"), StandardCharsets.UTF_8));
    }

    @Test
    void selectsOneSourceByIdOrAllOfThem() {
        assertThat(VocabImport.select("nchlt")).extracting(VocabularySource::id).containsExactly("nchlt");
        assertThat(VocabImport.select("all")).hasSameSizeAs(VocabImport.SOURCES);
        assertThatThrownBy(() -> VocabImport.select("statssa")).isInstanceOf(IllegalArgumentException.class);
    }
}
