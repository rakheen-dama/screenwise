package za.co.screenwise.core;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import za.co.screenwise.core.testsupport.DataDirectory;
import za.co.screenwise.core.testsupport.SkeletonMarkerScan;

/**
 * Every deliberately thin piece of the walking skeleton, and every e2e spec written ahead of its
 * feature, says which task completes it (ADR 0008). This test keeps those markers honest across
 * both modules and the e2e suite: each must be well formed and name a task that exists and is not
 * done yet.
 */
class SkeletonMarkersTest {

    private static final Path REPOSITORY = DataDirectory.find().resolve("..").normalize();
    private static final List<Path> ROOTS = List.of(
            REPOSITORY.resolve("screenwise-core/src"),
            REPOSITORY.resolve("screenwise-app/src"),
            REPOSITORY.resolve("e2e/tests"));
    private static final Path TASKS = REPOSITORY.resolve("docs/plan/tasks");

    @Test
    void everyMarkerNamesATaskThatIsNotDoneYet() {
        assertThat(SkeletonMarkerScan.problems(REPOSITORY, ROOTS, TASKS))
                .as("malformed, dangling or stale SKELETON markers and e2e fixmes")
                .isEmpty();
    }

    @Test
    void theMarkerPatternRecognisesOnlyTheAgreedForm() {
        assertThat(SkeletonMarkerScan.MARKER
                        .matcher("    // SKELETON: completed by T-020")
                        .find())
                .isTrue();
        assertThat(SkeletonMarkerScan.MARKER
                        .matcher("// SKELETON: done by T-020")
                        .find())
                .isFalse();
        assertThat(SkeletonMarkerScan.MARKER
                        .matcher("// SKELETON: completed by T-20")
                        .find())
                .isFalse();
    }

    @Test
    void theFixmePatternRecognisesOnlyTheAgreedForm() {
        assertThat(SkeletonMarkerScan.FIXME
                        .matcher("  test.fixme(true, \"T-033: per-category scores\");")
                        .find())
                .isTrue();
        assertThat(SkeletonMarkerScan.FIXME
                        .matcher("  test.fixme(true, 'T-033: scores');")
                        .find())
                .isTrue();
        assertThat(SkeletonMarkerScan.FIXME
                        .matcher("  test.fixme(\"T-033: scores\");")
                        .find())
                .isFalse();
        assertThat(SkeletonMarkerScan.FIXME
                        .matcher("  test.fixme(true, \"not yet\");")
                        .find())
                .isFalse();
    }
}
