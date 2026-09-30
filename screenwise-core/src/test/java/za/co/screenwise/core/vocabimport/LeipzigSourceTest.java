package za.co.screenwise.core.vocabimport;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import za.co.screenwise.core.data.DataFileKind;

class LeipzigSourceTest {

    private static final LeipzigSource.Corpus SAMPLE =
            new LeipzigSource.Corpus("leipzig-zz", "zu", "zz_mixed_2020_10K", new FrequencyList.Cutoff(3, 10));

    private static Path sample(Path work) throws IOException {
        return Samples.tarGz(
                work.resolve("zz_mixed_2020_10K.tar.gz"),
                Map.of(
                        "zz_mixed_2020_10K/zz_mixed_2020_10K-words.txt",
                        Samples.resource("leipzig/zz_mixed_2020_10K-words.txt"),
                        "zz_mixed_2020_10K/zz_mixed_2020_10K-sentences.txt",
                        Samples.resource("leipzig/zz_mixed_2020_10K-sentences.txt")));
    }

    @Test
    void countsTheSentencesNotTheirReadyMadeWordListToTheExpectedBytesEveryTime(@TempDir Path work) throws IOException {
        List<Map<String, byte[]>> runs = Samples.importTwice(
                new LeipzigSource(List.of(SAMPLE)), Samples.inputs("leipzig-zz", sample(work)), work);

        assertThat(runs.get(0)).containsOnlyKeys("words-zu-leipzig.txt");
        assertThat(new String(runs.get(0).get("words-zu-leipzig.txt"), StandardCharsets.UTF_8))
                .isEqualTo(Samples.text("leipzig/words-zu-leipzig.txt"));
        assertThat(runs.get(1).get("words-zu-leipzig.txt"))
                .isEqualTo(runs.get(0).get("words-zu-leipzig.txt"));
    }

    @Test
    void findsTheSentencesOfAnOlderArchiveWithoutACorpusFolder(@TempDir Path work) throws IOException {
        Path flat = Samples.tarGz(
                work.resolve("flat.tar.gz"),
                Map.of("zz_mixed_2020_10K-sentences.txt", Samples.resource("leipzig/zz_mixed_2020_10K-sentences.txt")));

        VocabularySource.Derived derived =
                new LeipzigSource(List.of(SAMPLE)).derive(Samples.inputs("leipzig-zz", flat));

        assertThat(derived.vocabularies().getFirst().tokens()).contains("stokvel", "umphakathi");
    }

    @Test
    void writesItsListsAsCandidatesTheEngineNeverLoads(@TempDir Path work) throws IOException {
        List<String> log = VocabularyImport.run(
                new LeipzigSource(List.of(SAMPLE)),
                Samples.inputs("leipzig-zz", sample(work)),
                Samples.syntheticLexicon(),
                work.resolve("out"));

        assertThat(new LeipzigSource().folder()).isEqualTo("candidates/leipzig");
        assertThat(DataFileKind.classify("candidates/leipzig/words-zu-leipzig.txt"))
                .isEqualTo(DataFileKind.BENIGN_VOCABULARY_CANDIDATE);
        assertThat(log).anyMatch(line -> line.startsWith("  candidates/leipzig/words-zu-leipzig.txt: "));
    }

    @Test
    void failsWhenTheArchiveHasNoSentencesFile(@TempDir Path work) throws IOException {
        LeipzigSource.Corpus other = new LeipzigSource.Corpus("leipzig-zz", "zu", "zz_web_2021_10K", SAMPLE.cutoff());

        assertThatThrownBy(() -> new LeipzigSource(List.of(other)).derive(Samples.inputs("leipzig-zz", sample(work))))
                .isInstanceOf(IOException.class)
                .hasMessageContaining("no member");
    }
}
