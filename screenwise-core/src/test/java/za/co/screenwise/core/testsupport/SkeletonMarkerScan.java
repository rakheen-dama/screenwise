package za.co.screenwise.core.testsupport;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Checks the placeholders a task leaves for a later one (ADR 0008): {@code // SKELETON: completed by
 * T-xxx} comments in sources and {@code test.fixme(true, "T-xxx: ...")} in e2e specs. Each must be
 * well formed and name a task file whose front-matter status is not {@code done}, so the task that
 * completes a placeholder cannot be finished while the placeholder stays.
 */
public final class SkeletonMarkerScan {

    /** The one agreed form of a skeleton comment. */
    public static final Pattern MARKER = Pattern.compile("// SKELETON: completed by (T-\\d{3})\\b");

    /** The one agreed form of an e2e spec written ahead of its feature. */
    public static final Pattern FIXME = Pattern.compile("test\\.fixme\\(\\s*true\\s*,\\s*[\"'`](T-\\d{3}):");

    private static final Set<String> SCANNED = Set.of("java", "ts", "js", "html", "css", "sql", "yml", "yaml");
    // These sources spell out the patterns and their counter-examples.
    private static final Set<String> SELF =
            Set.of("SkeletonMarkerScan.java", "SkeletonMarkerScanTest.java", "SkeletonMarkersTest.java");
    private static final Pattern STATUS = Pattern.compile("^status:\\s*(\\S+)\\s*$");

    private SkeletonMarkerScan() {}

    /**
     * Scans every source under {@code roots}.
     *
     * @param repository the directory that reported paths are relative to
     * @param roots directories to walk; one that does not exist is reported, not skipped
     * @param tasks the directory holding {@code T-xxx-*.md} task files
     * @return one message per problem, as {@code path:line reason}, in path order; empty when clean
     */
    public static List<String> problems(Path repository, List<Path> roots, Path tasks) {
        List<String> problems = new ArrayList<>();
        for (Path root : roots) {
            if (!Files.isDirectory(root)) {
                problems.add(repository.relativize(root) + " is not a directory");
                continue;
            }
            for (Path file : sources(root)) {
                scanFile(repository, file, tasks, problems);
            }
        }
        return problems;
    }

    private static void scanFile(Path repository, Path file, Path tasks, List<String> problems) {
        List<String> lines = read(file);
        for (int i = 0; i < lines.size(); i++) {
            String line = lines.get(i);
            String where = repository.relativize(file) + ":" + (i + 1);
            if (line.contains("SKELETON")) {
                check(
                                MARKER.matcher(line),
                                where,
                                "mentions SKELETON but is not '// SKELETON: completed by T-xxx'",
                                tasks)
                        .ifPresent(problems::add);
            }
            if (line.contains("test.fixme(")) {
                check(
                                FIXME.matcher(line),
                                where,
                                "has a test.fixme that is not 'test.fixme(true, \"T-xxx: ...\")'",
                                tasks)
                        .ifPresent(problems::add);
            }
        }
    }

    private static Optional<String> check(Matcher form, String where, String malformed, Path tasks) {
        if (!form.find()) {
            return Optional.of(where + " " + malformed);
        }
        String id = form.group(1);
        Optional<Path> task = taskFile(tasks, id);
        if (task.isEmpty()) {
            return Optional.of(where + " names " + id + ", which has no file in docs/plan/tasks");
        }
        Optional<String> status = status(task.get());
        if (status.isEmpty()) {
            return Optional.of(where + " names " + id + ", whose task file has no status");
        }
        if (status.get().equals("done")) {
            return Optional.of(
                    where + " names " + id + ", which is done: remove the marker or name the task that completes it");
        }
        return Optional.empty();
    }

    private static Optional<Path> taskFile(Path tasks, String id) {
        try (Stream<Path> files = Files.list(tasks)) {
            return files.filter(file -> file.getFileName().toString().startsWith(id + "-"))
                    .findFirst();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** The {@code status:} line of the front matter, the block between the first two {@code ---} lines. */
    private static Optional<String> status(Path task) {
        List<String> lines = read(task);
        if (lines.isEmpty() || !lines.getFirst().equals("---")) {
            return Optional.empty();
        }
        for (String line : lines.subList(1, lines.size())) {
            if (line.equals("---")) {
                break;
            }
            Matcher status = STATUS.matcher(line);
            if (status.matches()) {
                return Optional.of(status.group(1));
            }
        }
        return Optional.empty();
    }

    private static List<Path> sources(Path root) {
        try (Stream<Path> files = Files.walk(root)) {
            return files.filter(Files::isRegularFile)
                    .filter(file -> SCANNED.contains(extension(file)))
                    .filter(file -> !SELF.contains(file.getFileName().toString()))
                    .sorted()
                    .toList();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static String extension(Path file) {
        String name = file.getFileName().toString();
        int dot = name.lastIndexOf('.');
        return dot < 0 ? "" : name.substring(dot + 1);
    }

    private static List<String> read(Path file) {
        try {
            return Files.readAllLines(file, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
