package za.co.screenwise.core;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/**
 * Core depends on nothing outside the JDK. Stopgap until T-002's ArchUnit rule replaces it: a source
 * scan, because a dependency added to the POM would otherwise compile cleanly and nothing would fail.
 */
class JdkOnlyDependenciesTest {

    private static final Path MAIN_SOURCES = Path.of("src/main/java");

    @Test
    void mainSourcesImportOnlyTheJdkAndCore() throws IOException {
        assertThat(MAIN_SOURCES).isDirectory();
        List<String> offending = new ArrayList<>();
        try (Stream<Path> files = Files.walk(MAIN_SOURCES)) {
            files.filter(f -> f.toString().endsWith(".java")).forEach(f -> offending.addAll(foreignImports(f)));
        }

        assertThat(offending).isEmpty();
    }

    private static List<String> foreignImports(Path file) {
        try {
            return Files.readAllLines(file).stream()
                    .map(String::strip)
                    .filter(line -> line.startsWith("import "))
                    .map(line -> line.substring("import ".length()).replaceFirst("^static ", ""))
                    .filter(name -> !name.startsWith("java.") && !name.startsWith("za.co.screenwise.core."))
                    .map(name -> MAIN_SOURCES.relativize(file) + ": " + name)
                    .toList();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
