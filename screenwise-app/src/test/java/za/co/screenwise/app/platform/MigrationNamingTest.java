package za.co.screenwise.app.platform;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/** The migration rules from docs/standards/coding-standards.md, checked on the source tree. */
class MigrationNamingTest {

    private static final Path MIGRATIONS = Path.of("src/main/resources/db/migration");

    // V<yyyyMMddHHmm>__<what>.sql, with a plausible month, day, hour and minute.
    private static final Pattern NAME =
            Pattern.compile("V20\\d{2}(0[1-9]|1[0-2])(0[1-9]|[12]\\d|3[01])([01]\\d|2[0-3])[0-5]\\d__[a-z0-9_]+\\.sql");

    private static List<String> names() throws IOException {
        try (Stream<Path> files = Files.list(MIGRATIONS)) {
            return files.map(file -> file.getFileName().toString()).sorted().toList();
        }
    }

    @Test
    void everyMigrationFollowsTheNamingRule() throws IOException {
        assertThat(names())
                .isNotEmpty()
                .allSatisfy(name -> assertThat(name).as(name).matches(NAME));
    }

    @Test
    void noTwoMigrationsShareAVersion() throws IOException {
        List<String> versions = names().stream()
                .map(name -> name.substring(0, name.indexOf("__")))
                .toList();

        assertThat(versions).doesNotHaveDuplicates();
    }

    @Test
    void theFirstMigrationCreatesTheExtensionsIdempotently() throws IOException {
        String first = names().getFirst();
        String sql = Files.readString(MIGRATIONS.resolve(first), StandardCharsets.UTF_8);

        assertThat(first).endsWith("__extensions.sql");
        assertThat(sql)
                .contains("CREATE EXTENSION IF NOT EXISTS pg_trgm;")
                .contains("CREATE EXTENSION IF NOT EXISTS vector;");
    }
}
