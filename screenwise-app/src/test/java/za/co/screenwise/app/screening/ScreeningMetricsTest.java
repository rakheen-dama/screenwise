package za.co.screenwise.app.screening;

import static org.assertj.core.api.Assertions.assertThat;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import io.micrometer.prometheusmetrics.PrometheusConfig;
import io.micrometer.prometheusmetrics.PrometheusMeterRegistry;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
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

class ScreeningMetricsTest {

    private final SimpleMeterRegistry meters = new SimpleMeterRegistry();
    private final ScreeningMetrics metrics = new ScreeningMetrics(meters);

    private static ScreeningResult result(Verdict verdict, List<ReasonCode> reasons, Signal... signals) {
        return new ScreeningResult(
                verdict, 0.9, List.of(signals), reasons, new Versions(1, "none", 1), "zzsynthetic text");
    }

    private static Signal signal(Category category, Optional<TargetGroup> target, Severity severity) {
        return new Signal(SignalSource.LEXICON, category, target, severity, 0.9, new EvidenceRef("LEX-zz-0001"));
    }

    private double count(String name, String... tags) {
        return meters.get(name).tags(tags).counter().count();
    }

    @Test
    void everyCounterExistsAtZeroBeforeTheFirstRequest() {
        assertThat(count("screenwise.screen.decisions", "verdict", "REVIEW", "text_type", "GROUP_NAME"))
                .isZero();
        assertThat(count("screenwise.screen.reasons", "reason", "UNCERTAIN")).isZero();
        assertThat(count("screenwise.screen.categories", "category", "RESTRICTED_NAME"))
                .isZero();
        assertThat(count("screenwise.screen.target_groups", "target_group", "HIV_STATUS"))
                .isZero();
        assertThat(meters.get("screenwise.screen.engine")
                        .tags("text_type", "GROUP_NAME")
                        .timer()
                        .count())
                .isZero();
    }

    @Test
    void aDecisionCountsItsVerdictReasonsAndEngineTime() {
        metrics.record(
                TextType.GROUP_NAME,
                result(
                        Verdict.BLOCK,
                        List.of(ReasonCode.LEXICON_SEVERE, ReasonCode.CATEGORY_THRESHOLD),
                        signal(Category.PROFANITY, Optional.empty(), Severity.SEVERE)),
                1_500_000);

        assertThat(count("screenwise.screen.decisions", "verdict", "BLOCK", "text_type", "GROUP_NAME"))
                .isEqualTo(1);
        assertThat(count("screenwise.screen.decisions", "verdict", "ALLOW", "text_type", "GROUP_NAME"))
                .isZero();
        assertThat(count("screenwise.screen.reasons", "reason", "LEXICON_SEVERE"))
                .isEqualTo(1);
        assertThat(count("screenwise.screen.reasons", "reason", "CATEGORY_THRESHOLD"))
                .isEqualTo(1);
        assertThat(count("screenwise.screen.reasons", "reason", "UNCERTAIN")).isZero();
        var engine = meters.get("screenwise.screen.engine")
                .tags("text_type", "GROUP_NAME")
                .timer();
        assertThat(engine.count()).isEqualTo(1);
        assertThat(engine.totalTime(TimeUnit.MICROSECONDS)).isEqualTo(1500);
    }

    @Test
    void aCategoryAndATargetGroupCountOncePerDecisionHoweverManySignalsCarryThem() {
        metrics.record(
                TextType.GROUP_NAME,
                result(
                        Verdict.BLOCK,
                        List.of(ReasonCode.LEXICON_SEVERE),
                        signal(Category.HATE_SPEECH, Optional.of(TargetGroup.RACE), Severity.SEVERE),
                        signal(Category.HATE_SPEECH, Optional.of(TargetGroup.RACE), Severity.HIGH),
                        signal(Category.HATE_SPEECH, Optional.of(TargetGroup.RELIGION), Severity.LOW),
                        signal(Category.INSULT, Optional.empty(), Severity.MEDIUM)),
                1);

        assertThat(count("screenwise.screen.categories", "category", "HATE_SPEECH"))
                .isEqualTo(1);
        assertThat(count("screenwise.screen.categories", "category", "INSULT")).isEqualTo(1);
        assertThat(count("screenwise.screen.target_groups", "target_group", "RACE"))
                .isEqualTo(1);
        assertThat(count("screenwise.screen.target_groups", "target_group", "RELIGION"))
                .isEqualTo(1);
    }

    @Test
    void aCheckedButCleanCategoryIsNotCounted() {
        metrics.record(
                TextType.GROUP_NAME,
                result(Verdict.ALLOW, List.of(), signal(Category.SEXUAL, Optional.empty(), Severity.NONE)),
                1);

        assertThat(count("screenwise.screen.categories", "category", "SEXUAL")).isZero();
        assertThat(count("screenwise.screen.decisions", "verdict", "ALLOW", "text_type", "GROUP_NAME"))
                .isEqualTo(1);
    }

    @Test
    void theEngineTimerPublishesABoundedHistogramForPercentilesOnPrometheus() {
        var prometheus = new PrometheusMeterRegistry(PrometheusConfig.DEFAULT);
        new ScreeningMetrics(prometheus);

        String scrape = prometheus.scrape();
        long buckets = scrape.lines()
                .filter(line -> line.startsWith("screenwise_screen_engine_seconds_bucket{"))
                .count();

        assertThat(buckets).isBetween(10L, 80L);
        assertThat(scrape).contains("screenwise_screen_decisions_total{text_type=\"GROUP_NAME\",verdict=\"REVIEW\"} 0");
    }
}
