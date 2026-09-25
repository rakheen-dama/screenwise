package za.co.screenwise.app.decision;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;
import za.co.screenwise.core.engine.ReasonCode;
import za.co.screenwise.core.engine.ScreeningResult;
import za.co.screenwise.core.engine.Signal;

/** Named SQL parameters for one decision and its signals; the names match {@link JdbcDecisionRepository}. */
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
        row.put("createdAt", OffsetDateTime.ofInstant(decision.createdAt(), ZoneOffset.UTC));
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
        row.put("clientId", decision.clientId());
        row.put("source", signal.source().name());
        row.put("category", signal.category().name());
        row.put("targetGroup", signal.targetGroup().map(Enum::name).orElse(null));
        row.put("severity", signal.severity().name());
        row.put("score", signal.score());
        row.put("evidenceRef", signal.evidence().id());
        return row;
    }
}
