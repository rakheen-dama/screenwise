package za.co.screenwise.core;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import za.co.screenwise.core.engine.Versions;
import za.co.screenwise.core.testsupport.ExampleData;
import za.co.screenwise.core.testsupport.goldenset.GoldenSetHarness;
import za.co.screenwise.core.testsupport.goldenset.GoldenSetRun;

/** The synthetic golden items through the real engine, gated by exact match (testing-strategy.md). */
class SyntheticGoldenSetTest {

    @Test
    void everySyntheticGoldenItemGetsItsExpectedVerdictAndCategories() {
        ScreeningEngine engine = new ScreeningEngine(ExampleData.snapshot(1));

        GoldenSetRun run = GoldenSetHarness.run(ExampleData.goldenItems(), engine::screen);

        assertThat(run.outcomes()).hasSize(4);
        run.assertNoMismatches();
        assertThat(run.versions()).containsExactly(new Versions(1, "none", 1));
    }
}
