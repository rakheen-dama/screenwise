package za.co.screenwise.core;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import za.co.screenwise.core.testsupport.DataDirectory;

/**
 * Every deliberately thin piece of the walking skeleton says which task completes it (ADR 0008).
 * This test keeps those markers honest: each must be well formed and name a task file that exists.
 */
class SkeletonMarkersTest {

    private static final Path REPOSITORY = DataDirectory.find().resolve("..").normalize();
    private static final List<Path> SOURCES = List.of(
            REPOSITORY.resolve("screenwise-core/src/main/java"), REPOSITORY.resolve("screenwise-core/src/test/java"));
    private static final Path TASKS = REPOSITORY.resolve("docs/plan/tasks");
    private static final Pattern MARKER = Pattern.compile("// SKELETON: completed by (T-\\d{3})\\b");

    @Test
    void everySkeletonMarkerNamesAnExistingTask() throws IOException {
        List<String> markers = new ArrayList<>();
        List<String> problems = new ArrayList<>();
        for (Path file : javaFiles()) {
            List<String> lines = Files.readAllLines(file, StandardCharsets.UTF_8);
            for (int i = 0; i < lines.size(); i++) {
                String line = lines.get(i);
                if (!line.contains("SKELETON")) {
                    continue;
                }
                String where = REPOSITORY.relativize(file) + ":" + (i + 1);
                Matcher marker = MARKER.matcher(line);
                if (!marker.find()) {
                    problems.add(where + " mentions SKELETON but is not '// SKELETON: completed by T-xxx'");
                } else if (!taskExists(marker.group(1))) {
                    problems.add(where + " names " + marker.group(1) + ", which has no file in docs/plan/tasks");
                } else {
                    markers.add(where);
                }
            }
        }

        assertThat(problems).as("malformed or dangling SKELETON markers").isEmpty();
        // The skeleton has thin pieces until T-026 completes them; an empty scan means the scan is broken.
        assertThat(markers).as("SKELETON markers found").isNotEmpty();
    }

    @Test
    void theMarkerPatternRecognisesOnlyTheAgreedForm() {
        assertThat(MARKER.matcher("    // SKELETON: completed by T-020").find()).isTrue();
        assertThat(MARKER.matcher("// SKELETON: done by T-020").find()).isFalse();
        assertThat(MARKER.matcher("// SKELETON: completed by T-20").find()).isFalse();
    }

    private static boolean taskExists(String id) throws IOException {
        try (Stream<Path> files = Files.list(TASKS)) {
            return files.anyMatch(file -> file.getFileName().toString().startsWith(id + "-"));
        }
    }

    private static List<Path> javaFiles() throws IOException {
        List<Path> found = new ArrayList<>();
        for (Path root : SOURCES) {
            try (Stream<Path> files = Files.walk(root)) {
                files.filter(file -> file.toString().endsWith(".java"))
                        // This test's own sources mention SKELETON in its pattern and examples.
                        .filter(file -> !file.getFileName().toString().equals("SkeletonMarkersTest.java"))
                        .sorted()
                        .forEach(found::add);
            }
        }
        return found;
    }
}
