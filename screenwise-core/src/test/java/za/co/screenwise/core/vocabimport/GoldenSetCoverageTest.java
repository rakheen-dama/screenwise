package za.co.screenwise.core.vocabimport;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;
import za.co.screenwise.core.testsupport.ExampleData;
import za.co.screenwise.core.testsupport.goldenset.GoldenItem;

class GoldenSetCoverageTest {

    @Test
    void reportsCountsPerLanguageAndNeverAnItemsTextOrId() {
        List<GoldenItem> items = ExampleData.goldenItems();

        String report = GoldenSetCoverage.report(items, ExampleData.snapshot(1));

        String allRow = report.lines()
                .filter(line -> line.startsWith("| ALL |"))
                .findFirst()
                .orElseThrow();
        assertThat(allRow).startsWith("| ALL | " + items.size() + " | ");
        long asExpected = items.stream()
                .filter(item -> ExampleData.snapshot(1).screen(item.request()).verdict() == item.expectedVerdict())
                .count();
        assertThat(allRow).endsWith(" | " + asExpected + " |");
        for (GoldenItem item : items) {
            assertThat(report).doesNotContain(item.id());
            if (item.text().strip().length() > 3) {
                assertThat(report).doesNotContain(item.text());
            }
        }
    }
}
