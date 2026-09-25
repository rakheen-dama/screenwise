package za.co.screenwise.core.testsupport;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SkeletonMarkerScanTest {

    @TempDir
    Path repository;

    private Path sources;
    private Path specs;
    private Path tasks;

    @BeforeEach
    void layOutARepository() throws IOException {
        sources = Files.createDirectories(repository.resolve("module/src"));
        specs = Files.createDirectories(repository.resolve("e2e/tests"));
        tasks = Files.createDirectories(repository.resolve("docs/plan/tasks"));
        task("T-100-open-work.md", "todo");
        task("T-101-in-flight.md", "in_progress");
        task("T-200-finished-work.md", "done");
    }

    @Test
    void aMarkerNamingAnOpenTaskPasses() throws IOException {
        write(sources.resolve("Thin.java"), "class Thin {", "    // SKELETON: completed by T-100 (the rest)", "}");
        write(sources.resolve("Other.java"), "// SKELETON: completed by T-101");

        assertThat(scan()).isEmpty();
    }

    @Test
    void aMarkerNamingAMissingTaskFails() throws IOException {
        write(sources.resolve("Thin.java"), "// SKELETON: completed by T-999");

        assertThat(scan()).containsExactly("module/src/Thin.java:1 names T-999, which has no file in docs/plan/tasks");
    }

    @Test
    void aMarkerNamingADoneTaskFailsWithFileLineAndId() throws IOException {
        write(sources.resolve("pkg/Thin.java"), "package pkg;", "", "// SKELETON: completed by T-200 (was it?)");

        assertThat(scan())
                .containsExactly("module/src/pkg/Thin.java:3 names T-200, which is done: remove the marker"
                        + " or fixme, or name the task that completes it");
    }

    @Test
    void aMalformedMarkerFails() throws IOException {
        write(sources.resolve("Thin.java"), "// SKELETON: done by T-100");

        assertThat(scan()).singleElement().asString().startsWith("module/src/Thin.java:1 mentions SKELETON");
    }

    @Test
    void anE2eFixmeNamingADoneTaskFails() throws IOException {
        write(
                specs.resolve("api/flow.spec.ts"),
                "test('flow', async () => {",
                "  test.fixme(true, \"T-200: built already\");",
                "});");

        assertThat(scan())
                .containsExactly("e2e/tests/api/flow.spec.ts:2 names T-200, which is done: remove the marker"
                        + " or fixme, or name the task that completes it");
    }

    @Test
    void anE2eFixmeNamingAnOpenTaskPassesInEitherQuoteStyle() throws IOException {
        write(
                specs.resolve("flow.spec.ts"),
                "  test.fixme(true, \"T-100: not built yet\");",
                "  test.fixme(true, 'T-101: not built yet');");

        assertThat(scan()).isEmpty();
    }

    @Test
    void aFixmeWithoutATaskIdFails() throws IOException {
        write(specs.resolve("flow.spec.ts"), "  test.fixme(true, \"some day\");");

        assertThat(scan()).singleElement().asString().startsWith("e2e/tests/flow.spec.ts:1 has a test.fixme");
    }

    @Test
    void everyMarkerOnALineIsChecked() throws IOException {
        write(
                specs.resolve("flow.spec.ts"),
                "  test.fixme(true, \"T-100: open\"); test.fixme(true, \"T-200: built already\");");

        assertThat(scan()).singleElement().asString().contains("names T-200, which is done");
    }

    @Test
    void aMalformedMarkerAfterAWellFormedOneOnTheSameLineFails() throws IOException {
        write(sources.resolve("Thin.java"), "// SKELETON: completed by T-100 // SKELETON: done by T-100");

        assertThat(scan()).singleElement().asString().startsWith("module/src/Thin.java:1 mentions SKELETON");
    }

    @Test
    void aTaskFileWithoutAStatusFails() throws IOException {
        Files.writeString(tasks.resolve("T-300-no-status.md"), "---\nid: T-300\n---\n", StandardCharsets.UTF_8);
        write(sources.resolve("Thin.java"), "// SKELETON: completed by T-300");

        assertThat(scan()).containsExactly("module/src/Thin.java:1 names T-300, whose task file has no status");
    }

    @Test
    void aMissingSourceRootFailsRatherThanScanningNothing() {
        List<String> problems = SkeletonMarkerScan.problems(repository, List.of(repository.resolve("gone")), tasks);

        assertThat(problems).containsExactly("gone is not a directory");
    }

    @Test
    void aQuotedDoneStatusCountsAsDone() throws IOException {
        task("T-301-quoted.md", "\"done\"");
        write(sources.resolve("Thin.java"), "// SKELETON: completed by T-301");

        assertThat(scan()).singleElement().asString().contains("names T-301, which is done");
    }

    @Test
    void anUnrecognisedStatusFailsRatherThanCountingAsOpen() throws IOException {
        task("T-302-typo.md", "dnoe");
        write(sources.resolve("Thin.java"), "// SKELETON: completed by T-302");

        assertThat(scan())
                .containsExactly("module/src/Thin.java:1 names T-302, whose task file has unrecognised status dnoe");
    }

    @Test
    void aStatusLineInTheTaskBodyIsNotRead() throws IOException {
        // task() writes "status: done" below the front matter; only the front matter counts.
        write(sources.resolve("Thin.java"), "// SKELETON: completed by T-100");

        assertThat(scan()).isEmpty();
    }

    @Test
    void everyFileTypeIsScannedAndBinaryFilesDoNotBreakTheScan() throws IOException {
        write(sources.resolve("logback.xml"), "<!-- // SKELETON: completed by T-999 -->");
        Files.write(sources.resolve("logo.png"), new byte[] {(byte) 0x89, 'P', 'N', 'G', (byte) 0xFF, (byte) 0xFE});

        assertThat(scan())
                .containsExactly("module/src/logback.xml:1 names T-999, which has no file in docs/plan/tasks");
    }

    @Test
    void onlyTheScannersOwnSourcesAreExcludedAndOnlyByPath() throws IOException {
        Path own = repository.resolve("screenwise-core/src/test/java/za/co/screenwise/core/SkeletonMarkersTest.java");
        write(own, "// SKELETON: done by T-100");
        write(sources.resolve("SkeletonMarkersTest.java"), "// SKELETON: done by T-100");

        assertThat(SkeletonMarkerScan.problems(
                        repository, List.of(repository.resolve("screenwise-core"), sources), tasks))
                .singleElement()
                .asString()
                .startsWith("module/src/SkeletonMarkersTest.java:1 mentions SKELETON");
    }

    private List<String> scan() {
        return SkeletonMarkerScan.problems(repository, List.of(sources, specs), tasks);
    }

    private void task(String name, String status) throws IOException {
        Files.writeString(
                tasks.resolve(name),
                "---\nid: " + name.substring(0, 5) + "\nstatus: " + status + "\n---\n\n## Goal\n\nstatus: done\n",
                StandardCharsets.UTF_8);
    }

    private static void write(Path file, String... lines) throws IOException {
        Files.createDirectories(file.getParent());
        Files.write(file, List.of(lines), StandardCharsets.UTF_8);
    }
}
