package za.co.screenwise.core.vocabimport;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayInputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Map;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ArchivesTest {

    @TempDir
    Path work;

    private static byte[] bytes(String text) {
        return text.getBytes(StandardCharsets.UTF_8);
    }

    private Path tar() throws IOException {
        return Samples.tarGz(
                work.resolve("sample.tar.gz"),
                Map.of(
                        "corpus/a-first.txt", bytes("x".repeat(700)),
                        "corpus/b-sentences.txt", bytes("1\tUmphakathi uyamema.\n"),
                        "corpus/c-last.txt", bytes("last")));
    }

    @Test
    void readsATarMemberAfterOthersOfAnySize() throws IOException {
        String[] read = new String[1];

        Archives.tarGzMember(
                tar(),
                name -> name.endsWith("-sentences.txt"),
                in -> read[0] = new String(in.readAllBytes(), StandardCharsets.UTF_8));

        assertThat(read[0]).isEqualTo("1\tUmphakathi uyamema.\n");
    }

    @Test
    void readsOnlyTheMembersBytesEvenWhenTheReaderAsksForMore() throws IOException {
        byte[][] read = new byte[1][];

        Archives.tarGzMember(tar(), "corpus/c-last.txt"::equals, in -> {
            byte[] buffer = new byte[4096];
            int n = in.read(buffer, 0, buffer.length);
            read[0] = Arrays.copyOf(buffer, n);
            assertThat(in.read()).isEqualTo(-1);
        });

        assertThat(new String(read[0], StandardCharsets.UTF_8)).isEqualTo("last");
    }

    @Test
    void failsWhenNoTarMemberMatches() {
        assertThatThrownBy(() -> Archives.tarGzMember(tar(), "missing.txt"::equals, in -> {}))
                .isInstanceOf(IOException.class)
                .hasMessageContaining("no member");
    }

    @Test
    void failsOnATarCutShort() throws IOException {
        byte[] whole;
        try (var in = new GZIPInputStream(Files.newInputStream(tar()))) {
            whole = in.readAllBytes();
        }
        Path cut = work.resolve("cut.tar.gz");
        try (OutputStream out = new GZIPOutputStream(Files.newOutputStream(cut))) {
            out.write(whole, 0, 512 + 300);
        }

        assertThatThrownBy(() -> Archives.tarGzMember(cut, "missing.txt"::equals, in -> {}))
                .isInstanceOf(EOFException.class);
    }

    @Test
    void readsAZipWhoseOtherMemberNamesAreNotUtf8() throws IOException {
        Path zip = work.resolve("legacy.zip");
        try (var out = new ZipOutputStream(Files.newOutputStream(zip), StandardCharsets.ISO_8859_1)) {
            out.putNextEntry(new ZipEntry("1.Source/caf\u00e9 notes.txt"));
            out.write(bytes("x"));
            out.putNextEntry(new ZipEntry("2.Corpora/CORP.NCHLT.zz.CLEAN.2.0.txt"));
            out.write(bytes("Umphakathi"));
        }
        String[] read = new String[1];

        Archives.zipMember(
                zip, NchltSource::isCleanCorpus, in -> read[0] = new String(in.readAllBytes(), StandardCharsets.UTF_8));

        assertThat(read[0]).isEqualTo("Umphakathi");
    }

    @Test
    void refusesAMemberLargerThanTheLimitInsteadOfReadingItAll() throws IOException {
        Path zip = Samples.zip(work.resolve("big.zip"), Map.of("big.txt", bytes("x".repeat(5000))));

        assertThatThrownBy(() -> Archives.zipMember(
                        zip, "big.txt"::equals, 4096, in -> in.transferTo(OutputStream.nullOutputStream())))
                .isInstanceOf(IOException.class)
                .hasMessageContaining("refused");
        assertThatThrownBy(() -> Archives.tarGzMember(tar(), "corpus/a-first.txt"::equals, 512, in -> {}))
                .isInstanceOf(IOException.class)
                .hasMessageContaining("refused");
        assertThatThrownBy(() -> Archives.readAll(new ByteArrayInputStream(new byte[11]), 10))
                .isInstanceOf(IOException.class)
                .hasMessageContaining("refused");
        assertThat(Archives.readAll(new ByteArrayInputStream(new byte[10]), 10)).hasSize(10);
    }

    @Test
    void readsAZipMemberOfExactlyTheLimit() throws IOException {
        Path zip = Samples.zip(work.resolve("exact.zip"), Map.of("exact.txt", bytes("x".repeat(4096))));
        long[] read = new long[1];

        Archives.zipMember(
                zip, "exact.txt"::equals, 4096, in -> read[0] = in.transferTo(OutputStream.nullOutputStream()));

        assertThat(read[0]).isEqualTo(4096);
    }

    @Test
    void refusesAZipWhereMoreThanOneOrNoMemberMatches() throws IOException {
        Path zip = Samples.zip(work.resolve("two.zip"), Map.of("a.dic", bytes("a"), "b.dic", bytes("b")));

        assertThatThrownBy(() -> Archives.zipMember(zip, name -> name.endsWith(".dic"), in -> {}))
                .isInstanceOf(IOException.class)
                .hasMessageContaining("more than one");
        assertThatThrownBy(() -> Archives.zipMember(zip, name -> name.endsWith(".aff"), in -> {}))
                .isInstanceOf(IOException.class)
                .hasMessageContaining("no member");
    }
}
