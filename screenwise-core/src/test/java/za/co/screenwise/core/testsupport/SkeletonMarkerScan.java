package za.co.screenwise.core.testsupport;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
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

    // These sources spell out the patterns and their counter-examples. Excluded by path, not by name,
    // so a same-named file anywhere else is still scanned.
    private static final Set<Path> SELF = Set.of(
            Path.of("screenwise-core/src/test/java/za/co/screenwise/core/SkeletonMarkersTest.java"),
            Path.of("screenwise-core/src/test/java/za/co/screenwise/core/testsupport/SkeletonMarkerScan.java"),
            Path.of("screenwise-core/src/test/java/za/co/screenwise/core/testsupport/SkeletonMarkerScanTest.java"));
    // The statuses scripts/tasks.py accepts; anything else is reported rather than read as open.
    private static final Set<String> STATUSES = Set.of("todo", "in_progress", "review", "done", "blocked");
    private static final Pattern STATUS = Pattern.compile("^status:(.*)$");

    private SkeletonMarkerScan() {}

    /**
     * Scans every file under {@code roots}, whatever its type, so a marker in a new kind of file is not
     * missed.
     *
     * @param repository the directory that reported paths are relative to
     * @param roots directories to walk; one that does not exist is reported, not skipped
     * @param tasks the directory holding {@code T-xxx-*.md} task files
     * @return one message per problem, as {@code path:line reason}, in path order; empty when clean
     */
    public static List<String> problems(Path repository, List<Path> roots, Path tasks) {
        Map<String, Path> taskFiles = taskFiles(tasks);
        List<String> problems = new ArrayList<>();
        for (Path root : roots) {
            if (!Files.isDirectory(root)) {
                problems.add(repository.relativize(root) + " is not a directory");
                continue;
            }
            for (Path file : files(repository, root)) {
                scanFile(repository, file, taskFiles, problems);
            }
        }
        return problems;
    }

    private static void scanFile(Path repository, Path file, Map<String, Path> tasks, List<String> problems) {
        List<String> lines = read(file);
        for (int i = 0; i < lines.size(); i++) {
            String line = lines.get(i);
            String where = repository.relativize(file) + ":" + (i + 1);
            check(
                    line,
                    "SKELETON",
                    MARKER,
                    where,
                    "mentions SKELETON but is not '// SKELETON: completed by T-xxx'",
                    tasks,
                    problems);
            check(
                    line,
                    "test.fixme(",
                    FIXME,
                    where,
                    "has a test.fixme that is not 'test.fixme(true, \"T-xxx: ...\")'",
                    tasks,
                    problems);
        }
    }

    /** Checks every mention on the line: each must be in the agreed form and name an open task. */
    private static void check(
            String line,
            String mention,
            Pattern form,
            String where,
            String malformed,
            Map<String, Path> tasks,
            List<String> problems) {
        int mentions = occurrences(line, mention);
        if (mentions == 0) {
            return;
        }
        int wellFormed = 0;
        Matcher marker = form.matcher(line);
        while (marker.find()) {
            wellFormed++;
            checkTask(marker.group(1), where, tasks).ifPresent(problems::add);
        }
        if (wellFormed < mentions) {
            problems.add(where + " " + malformed);
        }
    }

    private static int occurrences(String line, String mention) {
        int count = 0;
        for (int at = line.indexOf(mention); at >= 0; at = line.indexOf(mention, at + mention.length())) {
            count++;
        }
        return count;
    }

    private static Optional<String> checkTask(String id, String where, Map<String, Path> tasks) {
        Path task = tasks.get(id);
        if (task == null) {
            return Optional.of(where + " names " + id + ", which has no file in docs/plan/tasks");
        }
        Optional<String> status = status(task);
        if (status.isEmpty()) {
            return Optional.of(where + " names " + id + ", whose task file has no status");
        }
        if (!STATUSES.contains(status.get())) {
            return Optional.of(where + " names " + id + ", whose task file has unrecognised status " + status.get());
        }
        if (status.get().equals("done")) {
            return Optional.of(where + " names " + id
                    + ", which is done: remove the marker or fixme, or name the task that completes it");
        }
        return Optional.empty();
    }

    /** Task files by id, from names of the form {@code T-xxx-slug.md}. */
    private static Map<String, Path> taskFiles(Path tasks) {
        try (Stream<Path> files = Files.list(tasks)) {
            return files.filter(file -> file.getFileName().toString().matches("T-\\d{3}-.*\\.md"))
                    .collect(Collectors.toMap(
                            file -> file.getFileName().toString().substring(0, 5), file -> file));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /**
     * The {@code status:} value of the front matter, the block between the first two {@code ---} lines,
     * with surrounding quotes removed as {@code scripts/tasks.py} does.
     */
    private static Optional<String> status(Path task) {
        List<String> lines = read(task);
        if (lines.isEmpty() || !lines.getFirst().strip().equals("---")) {
            return Optional.empty();
        }
        for (String line : lines.subList(1, lines.size())) {
            if (line.strip().equals("---")) {
                break;
            }
            Matcher status = STATUS.matcher(line);
            if (status.matches()) {
                return Optional.of(status.group(1).strip().replaceAll("^[\"']+|[\"']+$", ""));
            }
        }
        return Optional.empty();
    }

    private static List<Path> files(Path repository, Path root) {
        try (Stream<Path> files = Files.walk(root)) {
            return files.filter(Files::isRegularFile)
                    .filter(file -> !SELF.contains(repository.relativize(file)))
                    .sorted()
                    .toList();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    // ISO-8859-1 decodes any byte sequence, so binary files read without error; the markers are ASCII.
    private static List<String> read(Path file) {
        try {
            return Files.readAllLines(file, StandardCharsets.ISO_8859_1);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
