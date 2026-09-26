package za.co.screenwise.app.platform;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/**
 * Merged migrations are never edited. Flyway only notices an edit when it validates against a
 * database that already ran the old version, so this compares every migration with the list of
 * checksums committed next to the tests. A new migration adds its own line
 * ({@code shasum -a 256 V*.sql} in the migration directory prints it); an existing line never changes.
 */
class MigrationChecksumTest {

    private static final Path MIGRATIONS = Path.of("src/main/resources/db/migration");
    private static final Path CHECKSUMS = Path.of("src/test/resources/db/migration.sha256");

    private static Map<String, String> listed() throws IOException {
        return Files.readAllLines(CHECKSUMS, StandardCharsets.UTF_8).stream()
                .filter(line -> !line.isBlank() && !line.startsWith("#"))
                .map(line -> line.split("\\s+", 2))
                .collect(Collectors.toMap(parts -> parts[1], parts -> parts[0], (a, b) -> a, TreeMap::new));
    }

    private static Map<String, String> actual() throws IOException {
        try (Stream<Path> files = Files.list(MIGRATIONS)) {
            return files.collect(Collectors.toMap(
                    file -> file.getFileName().toString(), MigrationChecksumTest::sha256, (a, b) -> a, TreeMap::new));
        }
    }

    private static String sha256(Path file) {
        try {
            return HexFormat.of()
                    .formatHex(MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(file)));
        } catch (IOException | NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    @Test
    void everyMigrationIsListed() throws IOException {
        assertThat(listed().keySet())
                .as("add a line to %s for each new migration; never delete one", CHECKSUMS)
                .containsExactlyElementsOf(actual().keySet());
    }

    @Test
    void noListedMigrationHasChanged() throws IOException {
        Map<String, String> listed = listed();
        actual().forEach((name, checksum) -> {
            if (listed.containsKey(name)) {
                assertThat(checksum)
                        .as("%s changed after it was listed: merged migrations are never edited, add a new one", name)
                        .isEqualTo(listed.get(name));
            }
        });
    }
}
