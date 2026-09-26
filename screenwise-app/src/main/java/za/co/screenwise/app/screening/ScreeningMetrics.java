package za.co.screenwise.app.screening;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.time.Duration;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.TimeUnit;
import org.springframework.stereotype.Component;
import za.co.screenwise.core.engine.ReasonCode;
import za.co.screenwise.core.engine.ScreeningResult;
import za.co.screenwise.core.engine.Signal;
import za.co.screenwise.core.engine.TextType;
import za.co.screenwise.core.engine.Verdict;
import za.co.screenwise.core.taxonomy.Category;
import za.co.screenwise.core.taxonomy.Severity;
import za.co.screenwise.core.taxonomy.TargetGroup;

/**
 * What the first call decided, counted, and how long the engine took (docs/runbook/metrics.md).
 * Every meter is registered up front with tag values taken from enums, so a series exists at zero
 * before the first request and no tag can carry client text.
 *
 * <p>The whole engine call is timed, not each stage: the stage breakdown is T-038's JMH benchmark,
 * and in production the question is whether the engine or what surrounds it is slow, which this
 * timer next to {@code http.server.requests} answers.
 */
@Component
class ScreeningMetrics {

    private final Map<TextType, Timer> engine = new EnumMap<>(TextType.class);
    private final Map<TextType, Map<Verdict, Counter>> decisions = new EnumMap<>(TextType.class);
    private final Map<ReasonCode, Counter> reasons = new EnumMap<>(ReasonCode.class);
    private final Map<Category, Counter> categories = new EnumMap<>(Category.class);
    private final Map<TargetGroup, Counter> targetGroups = new EnumMap<>(TargetGroup.class);

    ScreeningMetrics(MeterRegistry meters) {
        for (TextType type : TextType.values()) {
            engine.put(
                    type,
                    Timer.builder("screenwise.screen.engine")
                            .tag("text_type", type.name())
                            // 10 µs to 1 s, not the default 1 ms to 30 s: the engine runs in microseconds, and under
                            // the
                            // default every sample would land in the first bucket.
                            .publishPercentileHistogram()
                            .minimumExpectedValue(Duration.ofNanos(10_000))
                            .maximumExpectedValue(Duration.ofSeconds(1))
                            .register(meters));
            Map<Verdict, Counter> byVerdict = new EnumMap<>(Verdict.class);
            for (Verdict verdict : Verdict.values()) {
                byVerdict.put(
                        verdict,
                        meters.counter(
                                "screenwise.screen.decisions", "verdict", verdict.name(), "text_type", type.name()));
            }
            decisions.put(type, byVerdict);
        }
        for (ReasonCode reason : ReasonCode.values()) {
            reasons.put(reason, meters.counter("screenwise.screen.reasons", "reason", reason.name()));
        }
        for (Category category : Category.values()) {
            categories.put(category, meters.counter("screenwise.screen.categories", "category", category.name()));
        }
        for (TargetGroup group : TargetGroup.values()) {
            targetGroups.put(group, meters.counter("screenwise.screen.target_groups", "target_group", group.name()));
        }
    }

    /**
     * Counts one engine result: its verdict, each reason code, and each category and target group
     * that at least one signal above {@link Severity#NONE} carries, once per decision.
     */
    void record(TextType type, ScreeningResult result, long engineNanos) {
        meter(engine, type).record(engineNanos, TimeUnit.NANOSECONDS);
        meter(meter(decisions, type), result.verdict()).increment();
        for (ReasonCode reason : result.reasonCodes()) {
            meter(reasons, reason).increment();
        }
        EnumSet<Category> seenCategories = EnumSet.noneOf(Category.class);
        EnumSet<TargetGroup> seenGroups = EnumSet.noneOf(TargetGroup.class);
        for (Signal signal : result.signals()) {
            if (signal.severity() != Severity.NONE) {
                seenCategories.add(signal.category());
                signal.targetGroup().ifPresent(seenGroups::add);
            }
        }
        seenCategories.forEach(category -> meter(categories, category).increment());
        seenGroups.forEach(group -> meter(targetGroups, group).increment());
    }

    /** The constructor fills every map for every enum value, so a lookup always finds its meter. */
    private static <K extends Enum<K>, M> M meter(Map<K, M> meters, K key) {
        return Objects.requireNonNull(meters.get(key), key::name);
    }
}
