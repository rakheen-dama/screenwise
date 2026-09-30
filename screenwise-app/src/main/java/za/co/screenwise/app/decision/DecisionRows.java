package za.co.screenwise.app.decision;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import za.co.screenwise.app.platform.Redacted;
import za.co.screenwise.core.data.LexiconLoader;
import za.co.screenwise.core.engine.EvidenceRef;
import za.co.screenwise.core.engine.ReasonCode;
import za.co.screenwise.core.engine.ScreeningResult;
import za.co.screenwise.core.engine.Signal;
import za.co.screenwise.core.engine.SignalSource;
import za.co.screenwise.core.engine.Verdict;
import za.co.screenwise.core.engine.Versions;
import za.co.screenwise.core.taxonomy.Category;
import za.co.screenwise.core.taxonomy.Severity;
import za.co.screenwise.core.taxonomy.TargetGroup;

/**
 * Named SQL parameters for one decision and its signals, and the rows read back; the names match
 * {@link JdbcDecisionRepository}.
 */
final class DecisionRows {

    private DecisionRows() {}

    static Map<String, @Nullable Object> decision(DecisionRecord decision) {
        ScreeningResult result = decision.result();
        Map<String, @Nullable Object> row = new HashMap<>();
        row.put("id", decision.id());
        row.put("clientId", decision.clientId());
        row.put("textType", decision.request().textType().name());
        row.put("policyProfile", decision.request().policyProfile());
        row.put("originalText", decision.request().text());
        row.put("normalisedText", result.normalisedText());
        row.put("verdict", result.verdict().name());
        row.put("confidence", result.confidence());
        row.put(
                "reasonCodes",
                result.reasonCodes().stream().map(ReasonCode::name).toArray(String[]::new));
        row.put("lexiconVersion", result.versions().lexicon());
        row.put("modelVersion", result.versions().model());
        row.put("policyVersion", result.versions().policy());
        row.put("createdAt", createdAt(decision));
        row.put("clientRef", decision.clientRef().orElse(null));
        return row;
    }

    static List<Map<String, @Nullable Object>> signals(DecisionRecord decision) {
        return decision.result().signals().stream()
                .map(signal -> signal(decision, signal))
                .toList();
    }

    private static Map<String, @Nullable Object> signal(DecisionRecord decision, Signal signal) {
        Map<String, @Nullable Object> row = new HashMap<>();
        row.put("decisionId", decision.id());
        // The other half of the foreign key to decision (id, created_at).
        row.put("decisionCreatedAt", createdAt(decision));
        row.put("clientId", decision.clientId());
        row.put("source", signal.source().name());
        row.put("category", signal.category().name());
        row.put("targetGroup", signal.targetGroup().map(Enum::name).orElse(null));
        row.put("severity", signal.severity().name());
        row.put("score", signal.score());
        row.put("evidenceRef", signal.evidence().id());
        row.put(
                "evidenceStart",
                signal.evidence().span().map(EvidenceRef.Span::start).orElse(null));
        row.put(
                "evidenceEnd",
                signal.evidence().span().map(EvidenceRef.Span::end).orElse(null));
        OptionalInt distance = signal.evidence().distance();
        row.put("evidenceDistance", distance.isPresent() ? distance.getAsInt() : null);
        return row;
    }

    private static OffsetDateTime createdAt(DecisionRecord decision) {
        return OffsetDateTime.ofInstant(decision.createdAt(), ZoneOffset.UTC);
    }

    /** Rebuilds a stored decision. An unknown stored constant fails naming the decision and column, never a value. */
    static StoredDecision stored(DecisionRow row, List<SignalRow> signals) {
        String where = "decision " + row.id();
        List<ReasonCode> reasonCodes = row.reasonCodes().isEmpty()
                ? List.of()
                : Arrays.stream(row.reasonCodes().split(",", -1))
                        .map(code -> constant(ReasonCode.class, code, where, "reason_codes"))
                        .toList();
        return new StoredDecision(
                row.id(),
                row.clientId(),
                Redacted.of(row.originalText()),
                constant(Verdict.class, row.verdict(), where, "verdict"),
                row.confidence(),
                reasonCodes,
                new Versions(row.lexiconVersion(), row.modelVersion(), row.policyVersion()),
                signals.stream().map(signal -> signal(signal, where)).toList(),
                row.createdAt().toInstant(),
                row.textHashed());
    }

    /**
     * A deep or human review's stored verdict. Both tables hold names of {@link DecisionVerdict}
     * constants (their check constraints); an unknown one fails naming the decision, never the value.
     */
    static StageVerdict stage(UUID decisionId, String table, StageRow row) {
        return new StageVerdict(
                constant(DecisionVerdict.class, row.verdict(), "decision " + decisionId, table + ".verdict"),
                row.rationale(),
                row.createdAt().toInstant());
    }

    private static Signal signal(SignalRow row, String where) {
        String target = row.targetGroup();
        SignalSource source = constant(SignalSource.class, row.source(), where, "decision_signal.source");
        Integer distance = row.evidenceDistance();
        if (distance != null && (!source.isFuzzy() || distance < 1 || distance > LexiconLoader.MAX_FUZZY_TOLERANCE)) {
            throw new IllegalStateException(
                    where + ": decision_signal.evidence has a distance that no fuzzy match gives");
        }
        return new Signal(
                source,
                constant(Category.class, row.category(), where, "decision_signal.category"),
                target == null
                        ? Optional.empty()
                        : Optional.of(constant(TargetGroup.class, target, where, "decision_signal.target_group")),
                constant(Severity.class, row.severity(), where, "decision_signal.severity"),
                row.score(),
                evidence(row, where));
    }

    private static EvidenceRef evidence(SignalRow row, String where) {
        Integer start = row.evidenceStart();
        Integer end = row.evidenceEnd();
        Integer distance = row.evidenceDistance();
        if (start == null && end == null) {
            if (distance != null) {
                throw new IllegalStateException(where + ": decision_signal.evidence has a distance without a span");
            }
            return new EvidenceRef(row.evidenceRef());
        }
        if (start == null || end == null) {
            throw new IllegalStateException(where + ": decision_signal.evidence has half a span");
        }
        return distance == null
                ? new EvidenceRef(row.evidenceRef(), start, end)
                : new EvidenceRef(row.evidenceRef(), start, end, distance);
    }

    private static <E extends Enum<E>> E constant(Class<E> type, String value, String where, String column) {
        try {
            return Enum.valueOf(type, value);
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException(where + ": " + column + " is not a known " + type.getSimpleName());
        }
    }

    /** One {@code decision} row as {@link JdbcDecisionRepository} selects it; reason codes comma-joined. */
    record DecisionRow(
            UUID id,
            String clientId,
            String originalText,
            String verdict,
            double confidence,
            String reasonCodes,
            long lexiconVersion,
            String modelVersion,
            long policyVersion,
            OffsetDateTime createdAt,
            boolean textHashed) {}

    /** One {@code deep_review} or {@code human_review} row; only deep review has a rationale. */
    record StageRow(String verdict, @Nullable String rationale, OffsetDateTime createdAt) {}

    /**
     * One {@code decision_signal} row as {@link JdbcDecisionRepository} selects it; the evidence
     * span is absent for evidence that covers no text, and the distance for all but a fuzzy match.
     */
    record SignalRow(
            String source,
            String category,
            @Nullable String targetGroup,
            String severity,
            double score,
            String evidenceRef,
            @Nullable Integer evidenceStart,
            @Nullable Integer evidenceEnd,
            @Nullable Integer evidenceDistance) {}
}
