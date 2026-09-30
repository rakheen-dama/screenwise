package za.co.screenwise.core.vocabimport;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class NchltSourceTest {

    private static final NchltSource.Corpus SAMPLE =
            new NchltSource.Corpus("nchlt-zz", "zu", "isiZulu", 321, new FrequencyList.Cutoff(2, 10));

    @Test
    void countsTheCleanCorpusWithoutItsLicenceBlockOrDocumentMarkersToTheExpectedBytesEveryTime(@TempDir Path work)
            throws IOException {
        Path zip = Samples.zip(
                work.resolve("corpora.nchlt.zz.zip"),
                Map.of(
                        "zz/2.Corpora/CORP.NCHLT.zz.CLEAN.2.0.txt",
                        Samples.resource("nchlt/CORP.NCHLT.zz.CLEAN.2.0.txt"),
                        "zz/2.Corpora/CORP.NCHLT.zz.RAW.2.0.txt",
                        Samples.resource("nchlt/CORP.NCHLT.zz.RAW.2.0.txt")));

        List<Map<String, byte[]>> runs =
                Samples.importTwice(new NchltSource(List.of(SAMPLE)), Samples.inputs("nchlt-zz", zip), work);

        assertThat(runs.get(0)).containsOnlyKeys("words-zu-nchlt.txt");
        assertThat(new String(runs.get(0).get("words-zu-nchlt.txt"), StandardCharsets.UTF_8))
                .isEqualTo(Samples.text("nchlt/words-zu-nchlt.txt"));
        assertThat(runs.get(1).get("words-zu-nchlt.txt")).isEqualTo(runs.get(0).get("words-zu-nchlt.txt"));
    }

    @Test
    void readsOnlyTheCleanCorpusMember() {
        assertThat(NchltSource.isCleanCorpus("zu/2.Corpora/CORP.NCHLT.zu.CLEAN.2.0.txt"))
                .isTrue();
        assertThat(NchltSource.isCleanCorpus("zu/2.Corpora/CORP.NCHLT.zu.RAW.2.0.txt"))
                .isFalse();
        assertThat(NchltSource.isCleanCorpus("zu/3.Lexica/FREQ.LEX.NCHLT.zu.txt"))
                .isFalse();
    }

    @Test
    void coversEveryOfficialLanguageOnce() {
        assertThat(NchltSource.CORPORA)
                .extracting(NchltSource.Corpus::language)
                .containsExactlyInAnyOrderElementsOf(Languages.OFFICIAL);
        assertThat(new NchltSource().pins()).doesNotHaveDuplicates().hasSize(Languages.OFFICIAL.size());
    }
}
