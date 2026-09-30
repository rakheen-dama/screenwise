package za.co.screenwise.core.vocabimport;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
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
