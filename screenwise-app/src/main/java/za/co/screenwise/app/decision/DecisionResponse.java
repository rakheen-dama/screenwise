package za.co.screenwise.app.decision;

import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import za.co.screenwise.core.engine.ReasonCode;
import za.co.screenwise.core.engine.Versions;

/**
 * The body of every decision call: screen, fetch and deep review (docs/design/03-api.md). Reason
 * codes say why; matched terms, rules, entry ids and the input text never appear.
 *
 * @param decisionId the decision's id, for polling and deep review
 * @param verdict the current verdict
 * @param confidence how sure the verdict is, in [0, 1]
 * @param categories per-category scores
 * @param reasonCodes why, in rule order
 * @param recommendedAction what the client may do next
 * @param versions lexicon, model and policy versions of the first call
 * @param rationale deep review's short explanation; absent until deep review has run
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
@Schema(description = "A screening decision. Never contains the input text or what matched.")
public record DecisionResponse(
        @Schema(example = "0199a7c2-5b1e-7c3a-9f10-2d4e6a8b0c12")
        UUID decisionId,

        @Schema(example = "BLOCK") DecisionVerdict verdict,
        @Schema(example = "1.0") double confidence,
        List<CategoryScore> categories,
        @Schema(example = "[\"CATEGORY_THRESHOLD\"]") List<ReasonCode> reasonCodes,
        @Schema(example = "NONE") RecommendedAction recommendedAction,
        Versions versions,

        @Schema(example = "Escalated to a human reviewer.") @Nullable
        String rationale) {

    public DecisionResponse {
        categories = List.copyOf(categories);
        reasonCodes = List.copyOf(reasonCodes);
    }

    /** The first call's answer. */
    public static DecisionResponse of(StoredDecision decision) {
        return of(decision, DecisionVerdict.of(decision.verdict()), null);
    }

    /** A deep-review answer: the first call's evidence under the deep-review verdict. */
    public static DecisionResponse of(StoredDecision decision, DecisionVerdict verdict, @Nullable String rationale) {
        return new DecisionResponse(
                decision.id(),
                verdict,
                decision.confidence(),
                CategoryScore.from(decision.signals()),
                decision.reasonCodes(),
                verdict.recommendedAction(),
                decision.versions(),
                rationale);
    }
}
