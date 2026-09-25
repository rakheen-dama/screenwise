package za.co.screenwise.core.testsupport.goldenset;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.StringReader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import za.co.screenwise.core.engine.TextType;
import za.co.screenwise.core.engine.Verdict;
import za.co.screenwise.core.engine.Versions;
import za.co.screenwise.core.taxonomy.Category;
import za.co.screenwise.core.taxonomy.Severity;

class GoldenSetReportTest {

    private static final String MARKER = "zzbadword";

    /** Two items whose text and note both carry the marker; the second is answered wrongly. */
    private static GoldenSetRun run(Versions second) {
        List<GoldenItem> items = List.of(item("GS-1", Verdict.ALLOW), item("GS-2", Verdict.BLOCK));
        return GoldenSetHarness.runObserved(
                items,
                request -> request.text().startsWith("GS-1")
                        ? new Observed(Verdict.ALLOW, List.of(), Optional.of(new Versions(1, "model-1", 1)))
                        : new Observed(
                                Verdict.ALLOW,
                                List.of(new Finding(Category.INSULT, Optional.empty(), Severity.LOW)),
                                Optional.of(second)));
    }

    private static GoldenItem item(String id, Verdict verdict) {
        return new GoldenItem(
                id,
                id + " " + MARKER + " society",
                TextType.GROUP_NAME,
                "default",
                verdict,
                verdict == Verdict.BLOCK
                        ? List.of(new ExpectedCategory(Category.PROFANITY, Optional.empty(), Optional.empty()))
                        : List.of(),
                List.of("en"),
                Optional.empty(),
                Set.of(GoldenTag.EVASION),
                "leetspeak form of " + MARKER);
    }

    private static Baseline baseline() {
        return Baseline.parse(
                "golden-set/baseline.json",
                new StringReader("{\"version\":1,\"limits\":[{\"category\":\"ALL\",\"language\":\"en\","
                        + "\"metric\":\"falseAllowRate\",\"maximum\":0.1}]}"));
    }

    @Test
    void writesMarkdownAndJsonNamingItemsByIdOnly(@TempDir Path dir) throws Exception {
        GoldenSetReport.write(run(new Versions(1, "model-1", 1)), Optional.of(baseline()), dir);

        String markdown = Files.readString(dir.resolve("golden-set-report.md"));
        String json = Files.readString(dir.resolve("golden-set-report.json"));
        for (String report : List.of(markdown, json)) {
            assertThat(report)
                    .contains("GS-2")
                    .doesNotContainIgnoringCase(MARKER)
                    .doesNotContain("society");
        }
    }

    @Test
    void theMarkdownShowsMetricsMismatchesAndBaselineFailures(@TempDir Path dir) throws Exception {
        GoldenSetReport.write(run(new Versions(1, "model-1", 1)), Optional.of(baseline()), dir);

        String markdown = Files.readString(dir.resolve("golden-set-report.md"));

        assertThat(markdown)
                .contains("Items: 2. Mismatches: 1.")
                .contains("| ALL | en | 2 |")
                .contains("| GS-2 | BLOCK | ALLOW | PROFANITY | INSULT |")
                .contains("falseAllowRate for ALL in en is 0.5000, above the baseline maximum 0.1000")
                .contains("lexicon 1, model model-1, policy 1")
                .doesNotContain("WARNING");
    }

    @Test
    void theJsonCarriesTheSameNumbers(@TempDir Path dir) throws Exception {
        GoldenSetReport.write(run(new Versions(1, "model-1", 1)), Optional.of(baseline()), dir);

        JsonNode json = JsonMapper.builder()
                .build()
                .readTree(dir.resolve("golden-set-report.json").toFile());

        assertThat(json.get("items").intValue()).isEqualTo(2);
        assertThat(json.get("mismatches").get(0).get("id").stringValue()).isEqualTo("GS-2");
        JsonNode allEn = json.get("cells").get(1);
        assertThat(allEn.get("category").stringValue()).isEqualTo("ALL");
        assertThat(allEn.get("language").stringValue()).isEqualTo("en");
        assertThat(allEn.get("falseAllowRate").doubleValue()).isEqualTo(0.5);
        // ALL/en has one false positive (INSULT) and no true positive: precision 0, defined.
        assertThat(allEn.get("precision").doubleValue()).isZero();
        // PROFANITY/en was expected and missed, never predicted: precision has nothing to divide by.
        JsonNode profanityEn = json.get("cells").get(3);
        assertThat(profanityEn.get("category").stringValue()).isEqualTo("PROFANITY");
        assertThat(profanityEn.get("language").stringValue()).isEqualTo("en");
        assertThat(profanityEn.get("precision").isNull()).isTrue();
        assertThat(json.get("confusion").get("ALL").get("BLOCK").get("ALLOW").intValue())
                .isEqualTo(1);
        assertThat(json.get("baselineFailures").size()).isEqualTo(1);
        assertThat(json.get("versions").size()).isEqualTo(1);
    }

    @Test
    void warnsWhenTheVersionsChangedMidRun(@TempDir Path dir) throws Exception {
        GoldenSetReport.write(run(new Versions(2, "model-1", 1)), Optional.empty(), dir);

        String markdown = Files.readString(dir.resolve("golden-set-report.md"));

        assertThat(markdown).contains("WARNING: 2 version sets answered").contains("No baseline was checked.");
    }
}
