package za.co.screenwise.core.testsupport.goldenset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.StringReader;
import java.util.List;
import java.util.Optional;
import java.util.OptionalDouble;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import za.co.screenwise.core.data.DataProblem;
import za.co.screenwise.core.data.DataValidationException;
import za.co.screenwise.core.engine.Verdict;
import za.co.screenwise.core.taxonomy.Category;
import za.co.screenwise.core.taxonomy.Severity;

class BaselineTest {

    private static final String SOURCE = "golden-set/baseline.json";

    /** GS-1 is right; GS-2 expected BLOCK and PROFANITY but got ALLOW and nothing. Recall 0.5 in en; falseAllowRate 1.0. */
    private static final GoldenSetRun RUN = GoldenSetHarness.runObserved(
            List.of(
                    GoldenSetHarnessTest.item(
                            "GS-1", Verdict.BLOCK, List.of(GoldenSetHarnessTest.profanity(Severity.LOW)), "en"),
                    GoldenSetHarnessTest.item(
                            "GS-2", Verdict.BLOCK, List.of(GoldenSetHarnessTest.profanity(Severity.LOW)), "en")),
            request -> request.text().equals("GS-1")
                    ? GoldenSetHarnessTest.observed(
                            Verdict.BLOCK, GoldenSetHarnessTest.finding(Category.PROFANITY, Severity.HIGH))
                    : GoldenSetHarnessTest.observed(Verdict.ALLOW));

    private static Baseline baseline(String limits) {
        return Baseline.parse(SOURCE, new StringReader("{\"version\":1,\"limits\":[" + limits + "]}"));
    }

    private static List<String> problems(String json) {
        try {
            Baseline.parse(SOURCE, new StringReader(json));
        } catch (DataValidationException e) {
            return e.problems().stream().map(DataProblem::message).toList();
        }
        throw new AssertionError("expected the baseline to be refused");
    }

    @Test
    void readsLimits() {
        Baseline baseline =
                baseline("{\"category\":\"PROFANITY\",\"language\":\"en\",\"metric\":\"recall\",\"minimum\":0.5},"
                        + "{\"category\":\"ALL\",\"language\":\"ALL\",\"metric\":\"falseAllowRate\",\"maximum\":0.01}");

        assertThat(baseline.limits())
                .containsExactly(
                        new BaselineLimit(
                                new CellKey("PROFANITY", "en"),
                                Metric.RECALL,
                                OptionalDouble.of(0.5),
                                OptionalDouble.empty()),
                        new BaselineLimit(
                                new CellKey("ALL", "ALL"),
                                Metric.FALSE_ALLOW_RATE,
                                OptionalDouble.empty(),
                                OptionalDouble.of(0.01)));
    }

    @Test
    void anEmptyBaselineIsValid() {
        assertThat(baseline("").limits()).isEmpty();
    }

    @Test
    void aMinimumThatIsMetExactlyPasses() {
        RUN.assertMeetsBaseline(
                baseline("{\"category\":\"PROFANITY\",\"language\":\"en\",\"metric\":\"recall\",\"minimum\":0.5}"));
    }

    @Test
    void aDropBelowAMinimumNamesMetricCategoryAndLanguage() {
        Baseline baseline =
                baseline("{\"category\":\"PROFANITY\",\"language\":\"en\",\"metric\":\"recall\",\"minimum\":0.6}");

        assertThatThrownBy(() -> RUN.assertMeetsBaseline(baseline))
                .isInstanceOf(AssertionError.class)
                .hasMessage("golden set is below its baseline:\n"
                        + "recall for PROFANITY in en is 0.5000, below the baseline minimum 0.6000");
    }

    @Test
    void aRiseAboveAMaximumFails() {
        assertThat(RUN.baselineFailures(baseline(
                        "{\"category\":\"ALL\",\"language\":\"ALL\",\"metric\":\"falseAllowRate\",\"maximum\":0.4}")))
                .containsExactly("falseAllowRate for ALL in ALL is 1.0000, above the baseline maximum 0.4000");
    }

    @Test
    void aMissingRowFails() {
        assertThat(RUN.baselineFailures(baseline(
                        "{\"category\":\"PROFANITY\",\"language\":\"zu\",\"metric\":\"recall\",\"minimum\":0.1}")))
                .containsExactly("recall for PROFANITY in zu has no items in this run");
    }

    @Test
    void anUndefinedMetricFails() {
        // No item is answered ALLOW, so falseAllowRate has nothing to divide by.
        GoldenSetRun allBlocked = GoldenSetHarness.runObserved(
                List.of(GoldenSetHarnessTest.item("GS-1", Verdict.BLOCK, List.of(), "en")),
                request -> GoldenSetHarnessTest.observed(Verdict.BLOCK));

        assertThat(allBlocked.baselineFailures(baseline(
                        "{\"category\":\"ALL\",\"language\":\"en\",\"metric\":\"falseAllowRate\",\"maximum\":0.1}")))
                .containsExactly("falseAllowRate for ALL in en is undefined in this run (nothing to divide by)");
    }

    @Test
    void comparesAfterRoundingToFourDecimals() {
        GoldenSetRun third = GoldenSetHarness.runObserved(
                List.of(
                        GoldenSetHarnessTest.item("GS-1", Verdict.ALLOW, List.of(), "en"),
                        GoldenSetHarnessTest.item("GS-2", Verdict.ALLOW, List.of(), "en"),
                        GoldenSetHarnessTest.item("GS-3", Verdict.ALLOW, List.of(), "en")),
                request ->
                        GoldenSetHarnessTest.observed(request.text().equals("GS-1") ? Verdict.ALLOW : Verdict.REVIEW));

        // 1/3 = 0.33333...; 0.3333 is met, 0.33334 is also met after rounding, 0.3334 is not.
        assertThat(
                        third.baselineFailures(
                                baseline(
                                        "{\"category\":\"ALL\",\"language\":\"en\",\"metric\":\"resolution\",\"minimum\":0.3333},"
                                                + "{\"category\":\"ALL\",\"language\":\"ALL\",\"metric\":\"resolution\",\"minimum\":0.33334}")))
                .isEmpty();
        assertThat(third.baselineFailures(baseline(
                        "{\"category\":\"ALL\",\"language\":\"en\",\"metric\":\"resolution\",\"minimum\":0.3334}")))
                .hasSize(1);
    }

    @Test
    void everyFailureIsListed() {
        assertThat(
                        RUN.baselineFailures(
                                baseline(
                                        "{\"category\":\"PROFANITY\",\"language\":\"en\",\"metric\":\"recall\",\"minimum\":0.9},"
                                                + "{\"category\":\"ALL\",\"language\":\"en\",\"metric\":\"resolution\",\"minimum\":1},"
                                                + "{\"category\":\"ALL\",\"language\":\"af\",\"metric\":\"resolution\",\"minimum\":1}")))
                .hasSize(2);
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "",
                "[]",
                "{",
                "{\"version\":1,\"limits\":[]} trailing",
                "{\"version\":1,\"version\":1,\"limits\":[]}"
            })
    void rejectsAFileThatIsNotOneJsonObject(String json) {
        assertThat(problems(json)).containsExactly("file is not one JSON object");
    }

    @ParameterizedTest
    @ValueSource(strings = {"{\"limits\":[]}", "{\"version\":2,\"limits\":[]}", "{\"version\":\"1\",\"limits\":[]}"})
    void rejectsAMissingOrWrongVersion(String json) {
        assertThat(problems(json)).containsExactly("version must be 1");
    }

    @Test
    void rejectsMissingLimitsAndUnknownFields() {
        assertThat(problems("{\"version\":1,\"zzbadword\":1}"))
                .containsExactly("baseline has an unknown field", "limits must be an array");
    }

    @Test
    void rejectsBadLimits() {
        assertThat(problems("{\"version\":1,\"limits\":["
                        + "\"x\","
                        + "{\"category\":\"PROFNITY\",\"language\":\"english\",\"metric\":\"accuracy\",\"minimum\":2,\"zz\":1},"
                        + "{\"category\":\"ALL\",\"language\":\"ALL\",\"metric\":\"recall\"},"
                        + "{\"category\":\"ALL\",\"language\":\"ALL\",\"metric\":\"recall\",\"minimum\":0.1,\"maximum\":0.9},"
                        + "{\"category\":\"PROFANITY\",\"language\":\"ALL\",\"metric\":\"resolution\",\"minimum\":0.9},"
                        + "{\"category\":\"ALL\",\"language\":\"ALL\",\"metric\":\"f1\",\"minimum\":0.5},"
                        + "{\"category\":\"ALL\",\"language\":\"ALL\",\"metric\":\"f1\",\"minimum\":0.6}"
                        + "]}"))
                .containsExactly(
                        "limits[0] must be an object",
                        "limits[1] has an unknown field",
                        "limits[1].category must be ALL or a category name",
                        "limits[1].language must be ALL or a printable language tag",
                        "limits[1].metric has an unknown value",
                        "limits[1].minimum must be a number from 0 to 1",
                        "limits[1] must have exactly one of minimum and maximum",
                        "limits[2] must have exactly one of minimum and maximum",
                        "limits[3] must have exactly one of minimum and maximum",
                        "limits[4].resolution is only defined for category ALL",
                        "limits[6] repeats an earlier category, language and metric");
    }

    @Test
    void problemsNeverRepeatValues() {
        assertThat(
                        problems(
                                "{\"version\":1,\"zzbadword\":1,\"limits\":[{\"category\":\"zzbadword\","
                                        + "\"language\":\"zzbadword\",\"metric\":\"zzbadword\",\"zzbadword\":1,\"minimum\":\"zzbadword\"}]}"))
                .isNotEmpty()
                .allSatisfy(message -> assertThat(message).doesNotContain("zzbadword"));
        assertThat(problems("{\"zzbadword\"")).containsExactly("file is not one JSON object");
    }

    @Test
    void aLimitHasExactlyOneBound() {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> new BaselineLimit(
                        new CellKey("ALL", "ALL"), Metric.RECALL, OptionalDouble.empty(), OptionalDouble.empty()));
        assertThatIllegalArgumentException()
                .isThrownBy(() -> new BaselineLimit(
                        new CellKey("INSULT", "ALL"), Metric.RESOLUTION, OptionalDouble.of(1), OptionalDouble.empty()));
    }

    @Test
    void cellKeysAreValidatedAndOrdered() {
        assertThatIllegalArgumentException().isThrownBy(() -> new CellKey("PROFNITY", "ALL"));
        assertThatIllegalArgumentException().isThrownBy(() -> new CellKey("ALL", "english"));
        assertThat(List.of(
                                new CellKey("INSULT", "af"),
                                new CellKey("PROFANITY", "ALL"),
                                new CellKey("ALL", "zu"),
                                new CellKey("ALL", "ALL"),
                                new CellKey("PROFANITY", "af"))
                        .stream()
                        .sorted()
                        .toList())
                .containsExactly(
                        new CellKey("ALL", "ALL"),
                        new CellKey("ALL", "zu"),
                        new CellKey("PROFANITY", "ALL"),
                        new CellKey("PROFANITY", "af"),
                        new CellKey("INSULT", "af"));
    }

    @Test
    void metricNamesRoundTrip() {
        for (Metric metric : Metric.values()) {
            assertThat(Metric.fromJsonName(metric.jsonName())).contains(metric);
        }
        assertThat(Metric.fromJsonName("accuracy")).isEqualTo(Optional.empty());
    }
}
