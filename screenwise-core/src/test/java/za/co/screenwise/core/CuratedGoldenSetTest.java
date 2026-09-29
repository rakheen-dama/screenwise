package za.co.screenwise.core;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestReporter;
import za.co.screenwise.core.engine.Versions;
import za.co.screenwise.core.testsupport.RepositoryData;
import za.co.screenwise.core.testsupport.goldenset.Baseline;
import za.co.screenwise.core.testsupport.goldenset.GoldenItem;
import za.co.screenwise.core.testsupport.goldenset.GoldenSetHarness;
import za.co.screenwise.core.testsupport.goldenset.GoldenSetLoader;
import za.co.screenwise.core.testsupport.goldenset.GoldenSetReport;
import za.co.screenwise.core.testsupport.goldenset.GoldenSetRun;
import za.co.screenwise.core.testsupport.goldenset.ItemOutcome;

/**
 * Every curated golden-set file through the engine built from the repository's own data, gated by
 * {@code baseline.json} (data/golden-set/README.md). The report lands in {@code target/golden-set/};
 * mismatches are published by id only, since the items hold real terms. This set never runs
 * through the API in e2e (testing-strategy.md).
 */
class CuratedGoldenSetTest {

    private static final Path REPORT = Path.of("target", "golden-set");

    @Test
    void everyCuratedGoldenFileMeetsTheCommittedBaseline(TestReporter reporter) throws IOException {
        Path directory = RepositoryData.goldenSet();
        List<GoldenItem> items = GoldenSetLoader.loadAll(directory);
        Baseline baseline;
        try (Reader in = Files.newBufferedReader(directory.resolve("baseline.json"), StandardCharsets.UTF_8)) {
            baseline = Baseline.parse("golden-set/baseline.json", in);
        }
        ScreeningEngine engine = new ScreeningEngine(RepositoryData.snapshot(1));

        GoldenSetRun run = GoldenSetHarness.run(items, engine::screen);
        GoldenSetReport.write(run, Optional.of(baseline), REPORT);

        reporter.publishEntry("goldenSet.items", String.valueOf(run.outcomes().size()));
        reporter.publishEntry(
                "goldenSet.mismatches", String.valueOf(run.mismatches().size()));
        reporter.publishEntry(
                "goldenSet.mismatchedIds",
                run.mismatches().stream()
                        .map(ItemOutcome::item)
                        .map(GoldenItem::id)
                        .collect(Collectors.joining(" ")));
        // A walk that found nothing would pass every limit vacuously.
        assertThat(items).isNotEmpty();
        assertThat(run.outcomes()).hasSameSizeAs(items);
        assertThat(run.versions()).containsExactly(new Versions(1, "none", 1));
        run.assertMeetsBaseline(baseline);
    }
}
