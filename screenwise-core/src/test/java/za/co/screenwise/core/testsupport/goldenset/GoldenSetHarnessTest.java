package za.co.screenwise.core.testsupport.goldenset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.Set;
import org.junit.jupiter.api.Test;
import za.co.screenwise.core.engine.EvidenceRef;
import za.co.screenwise.core.engine.ReasonCode;
import za.co.screenwise.core.engine.ScreeningResult;
import za.co.screenwise.core.engine.Signal;
import za.co.screenwise.core.engine.SignalSource;
import za.co.screenwise.core.engine.TextType;
import za.co.screenwise.core.engine.Verdict;
import za.co.screenwise.core.engine.Versions;
import za.co.screenwise.core.taxonomy.Category;
import za.co.screenwise.core.taxonomy.Severity;
import za.co.screenwise.core.taxonomy.TargetGroup;

/**
 * Metrics against numbers worked out by hand. Six items:
 *
 * <pre>
 * id    langs   expected                     observed
 * GS-1  en      ALLOW                        ALLOW
 * GS-2  en      BLOCK  PROFANITY >= HIGH     BLOCK  PROFANITY HIGH           TP
 * GS-3  en, af  BLOCK  PROFANITY >= HIGH     ALLOW  PROFANITY MEDIUM         FN (severity short), false allow
 * GS-4  af      ALLOW                        BLOCK  PROFANITY HIGH           FP, false block
 * GS-5  af      REVIEW                       REVIEW                          unresolved
 * GS-6  zu      BLOCK  HATE_SPEECH/RACE      BLOCK  HATE_SPEECH/NATIONALITY  FN (wrong target)
 * </pre>
 */
class GoldenSetHarnessTest {

    private static final Versions V1 = new Versions(1, "model-1", 1);

    private static final List<GoldenItem> ITEMS = List.of(
            item("GS-1", Verdict.ALLOW, List.of(), "en"),
            item("GS-2", Verdict.BLOCK, List.of(profanity(Severity.HIGH)), "en"),
            item("GS-3", Verdict.BLOCK, List.of(profanity(Severity.HIGH)), "en", "af"),
            item("GS-4", Verdict.ALLOW, List.of(), "af"),
            item("GS-5", Verdict.REVIEW, List.of(), "af"),
            item(
                    "GS-6",
                    Verdict.BLOCK,
                    List.of(new ExpectedCategory(
                            Category.HATE_SPEECH, Optional.of(TargetGroup.RACE), Optional.empty())),
                    "zu"));

    private static final Map<String, Observed> ANSWERS = Map.of(
            "GS-1", observed(Verdict.ALLOW),
            "GS-2", observed(Verdict.BLOCK, finding(Category.PROFANITY, Severity.HIGH)),
            "GS-3", observed(Verdict.ALLOW, finding(Category.PROFANITY, Severity.MEDIUM)),
            "GS-4", observed(Verdict.BLOCK, finding(Category.PROFANITY, Severity.HIGH)),
            "GS-5", observed(Verdict.REVIEW),
            "GS-6",
                    observed(
                            Verdict.BLOCK,
                            new Finding(Category.HATE_SPEECH, Optional.of(TargetGroup.NATIONALITY), Severity.SEVERE)));

    private static GoldenSetRun run() {
        // The stub answers by item text, which each item sets to its own id.
        return GoldenSetHarness.runObserved(ITEMS, request -> answer(request.text()));
    }

    private static double value(GoldenSetRun run, String subject, String language, Metric metric) {
        return run.value(new CellKey(subject, language), metric).orElseThrow();
    }

    @Test
    void precisionRecallAndF1PerCategoryAndLanguage() {
        GoldenSetRun run = run();

        assertThat(value(run, "PROFANITY", "ALL", Metric.PRECISION)).isEqualTo(0.5);
        assertThat(value(run, "PROFANITY", "ALL", Metric.RECALL)).isEqualTo(0.5);
        assertThat(value(run, "PROFANITY", "ALL", Metric.F1)).isEqualTo(0.5);

        assertThat(value(run, "PROFANITY", "en", Metric.PRECISION)).isEqualTo(1.0);
        assertThat(value(run, "PROFANITY", "en", Metric.RECALL)).isEqualTo(0.5);
        assertThat(value(run, "PROFANITY", "en", Metric.F1)).isCloseTo(2.0 / 3, within(1e-9));

        assertThat(value(run, "PROFANITY", "af", Metric.PRECISION)).isZero();
        assertThat(value(run, "PROFANITY", "af", Metric.RECALL)).isZero();
        assertThat(value(run, "PROFANITY", "af", Metric.F1)).isZero();
    }

    @Test
    void aSeverityShortfallIsAMissNotAFalseAlarm() {
        Cell cell = run().cell(new CellKey("PROFANITY", "en")).orElseThrow();

        assertThat(cell.truePositives()).isEqualTo(1);
        assertThat(cell.falseNegatives()).isEqualTo(1);
        assertThat(cell.falsePositives()).isZero();
    }

    @Test
    void aWrongTargetIsAMissAndPrecisionIsUndefined() {
        GoldenSetRun run = run();

        assertThat(value(run, "HATE_SPEECH", "zu", Metric.RECALL)).isZero();
        assertThat(run.value(new CellKey("HATE_SPEECH", "zu"), Metric.PRECISION))
                .isEmpty();
        assertThat(run.value(new CellKey("HATE_SPEECH", "zu"), Metric.F1)).isEmpty();
    }

    @Test
    void theAllRowIsMicroAveragedOverCategories() {
        GoldenSetRun run = run();

        // TP 1 (GS-2); FP 1 (GS-4); FN 2 (GS-3 PROFANITY, GS-6 HATE_SPEECH).
        assertThat(value(run, "ALL", "ALL", Metric.PRECISION)).isEqualTo(0.5);
        assertThat(value(run, "ALL", "ALL", Metric.RECALL)).isCloseTo(1.0 / 3, within(1e-9));
    }

    @Test
    void verdictMetricsOverAllItems() {
        GoldenSetRun run = run();

        assertThat(value(run, "ALL", "ALL", Metric.RESOLUTION)).isCloseTo(5.0 / 6, within(1e-9));
        assertThat(value(run, "ALL", "ALL", Metric.FALSE_ALLOW_RATE)).isEqualTo(0.5);
        assertThat(value(run, "ALL", "ALL", Metric.FALSE_BLOCK_RATE)).isCloseTo(1.0 / 3, within(1e-9));
    }

    @Test
    void verdictMetricsPerLanguageCountAnItemInEachOfItsLanguages() {
        GoldenSetRun run = run();

        assertThat(value(run, "ALL", "en", Metric.RESOLUTION)).isEqualTo(1.0);
        assertThat(value(run, "ALL", "en", Metric.FALSE_ALLOW_RATE)).isEqualTo(0.5);
        assertThat(value(run, "ALL", "en", Metric.FALSE_BLOCK_RATE)).isZero();

        assertThat(value(run, "ALL", "af", Metric.RESOLUTION)).isCloseTo(2.0 / 3, within(1e-9));
        assertThat(value(run, "ALL", "af", Metric.FALSE_ALLOW_RATE)).isEqualTo(1.0);
        assertThat(value(run, "ALL", "af", Metric.FALSE_BLOCK_RATE)).isEqualTo(1.0);

        assertThat(run.value(new CellKey("ALL", "zu"), Metric.FALSE_ALLOW_RATE)).isEmpty();
        assertThat(value(run, "ALL", "zu", Metric.FALSE_BLOCK_RATE)).isZero();
    }

    @Test
    void verdictMetricsAreNotDefinedOnCategoryRows() {
        assertThat(run().value(new CellKey("PROFANITY", "ALL"), Metric.RESOLUTION))
                .isEmpty();
    }

    @Test
    void aCellThatDoesNotExistHasNoValue() {
        assertThat(run().value(new CellKey("PROFANITY", "zu"), Metric.RECALL)).isEmpty();
        assertThat(run().cell(new CellKey("PROFANITY", "zu"))).isEmpty();
    }

    @Test
    void confusionOfVerdicts() {
        Map<Verdict, Map<Verdict, Integer>> all = run().confusion("ALL");

        assertThat(all.get(Verdict.ALLOW)).containsEntry(Verdict.ALLOW, 1).containsEntry(Verdict.BLOCK, 1);
        assertThat(all.get(Verdict.BLOCK)).containsEntry(Verdict.BLOCK, 2).containsEntry(Verdict.ALLOW, 1);
        assertThat(all.get(Verdict.REVIEW)).containsEntry(Verdict.REVIEW, 1);
        assertThat(run().confusion("af").get(Verdict.ALLOW)).containsEntry(Verdict.BLOCK, 1);
    }

    @Test
    void mismatchesAreItemsWithTheWrongVerdictOrCategories() {
        GoldenSetRun run = run();

        assertThat(run.mismatches()).extracting(outcome -> outcome.item().id()).containsExactly("GS-3", "GS-4", "GS-6");
        ItemOutcome gs6 = run.mismatches().get(2);
        assertThat(gs6.verdictMatches()).isTrue();
        assertThat(gs6.missed()).containsExactly(Category.HATE_SPEECH);
        assertThat(run.mismatches().get(1).unexpected()).containsExactly(Category.PROFANITY);
    }

    @Test
    void assertNoMismatchesNamesTheItemsByIdOnly() {
        assertThatThrownBy(() -> run().assertNoMismatches())
                .isInstanceOf(AssertionError.class)
                .hasMessageContaining("GS-3: expected BLOCK, got ALLOW; missed [PROFANITY]")
                .hasMessageContaining("GS-4: expected ALLOW, got BLOCK; unexpected [PROFANITY]")
                .hasMessageContaining("GS-6: expected BLOCK, got BLOCK; missed [HATE_SPEECH]");
    }

    @Test
    void aCleanRunHasNoMismatches() {
        GoldenSetRun run = GoldenSetHarness.runObserved(ITEMS.subList(0, 2), request -> answer(request.text()));

        run.assertNoMismatches();
        assertThat(run.mismatches()).isEmpty();
    }

    @Test
    void runsAScreeningResultFunctionThroughTheSameMetrics() {
        ScreeningResult blocked = new ScreeningResult(
                Verdict.BLOCK,
                1.0,
                List.of(
                        new Signal(
                                SignalSource.LEXICON,
                                Category.PROFANITY,
                                Severity.HIGH,
                                1.0,
                                new EvidenceRef("LEX-zz-1")),
                        new Signal(SignalSource.MODEL, Category.INSULT, Severity.NONE, 0.1, new EvidenceRef("m"))),
                List.of(ReasonCode.CATEGORY_THRESHOLD),
                V1,
                "");

        GoldenSetRun run = GoldenSetHarness.run(List.of(ITEMS.get(1)), request -> blocked);

        run.assertNoMismatches();
        assertThat(run.versions()).containsExactly(V1);
    }

    @Test
    void severityNoneSignalsAreNotFindings() {
        ScreeningResult allowed = new ScreeningResult(
                Verdict.ALLOW,
                1.0,
                List.of(new Signal(SignalSource.MODEL, Category.PROFANITY, Severity.NONE, 0.0, new EvidenceRef("m"))),
                List.of(),
                V1,
                "");

        assertThat(Observed.of(allowed).findings()).isEmpty();
    }

    @Test
    void recordsEveryVersionSetSeen() {
        Versions v2 = new Versions(2, "model-1", 1);
        GoldenSetRun run = GoldenSetHarness.runObserved(
                ITEMS.subList(0, 2),
                request -> request.text().equals("GS-1")
                        ? new Observed(Verdict.ALLOW, List.of(), Optional.of(V1))
                        : new Observed(
                                Verdict.BLOCK, List.of(finding(Category.PROFANITY, Severity.HIGH)), Optional.of(v2)));

        assertThat(run.versions()).containsExactlyInAnyOrder(V1, v2);
    }

    @Test
    void aScreenerThatFailsNamesTheItem() {
        assertThatThrownBy(() -> GoldenSetHarness.runObserved(ITEMS, request -> {
                    throw new IllegalStateException("boom");
                }))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("screening golden item GS-1 failed")
                .hasCauseInstanceOf(IllegalStateException.class);
    }

    @Test
    void anEmptyRunHasNoCells() {
        GoldenSetRun run = GoldenSetHarness.runObserved(List.of(), request -> observed(Verdict.ALLOW));

        assertThat(run.cells()).isEmpty();
        assertThat(run.value(new CellKey("ALL", "ALL"), Metric.RESOLUTION)).isEqualTo(OptionalDouble.empty());
    }

    private static Observed answer(String id) {
        Observed answer = ANSWERS.get(id);
        if (answer == null) {
            throw new IllegalArgumentException("no stub answer for " + id);
        }
        return answer;
    }

    static GoldenItem item(String id, Verdict verdict, List<ExpectedCategory> categories, String... languages) {
        return new GoldenItem(
                id,
                id,
                TextType.GROUP_NAME,
                "default",
                verdict,
                categories,
                List.of(languages),
                Optional.empty(),
                Set.of(),
                "");
    }

    static ExpectedCategory profanity(Severity minSeverity) {
        return new ExpectedCategory(Category.PROFANITY, Optional.empty(), Optional.of(minSeverity));
    }

    static Finding finding(Category category, Severity severity) {
        return new Finding(category, Optional.empty(), severity);
    }

    static Observed observed(Verdict verdict, Finding... findings) {
        return new Observed(verdict, List.of(findings), Optional.of(V1));
    }
}
