package za.co.screenwise.app.decision;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;
import za.co.screenwise.core.engine.Verdict;

class DecisionResponseTest {

    private final JsonMapper json = JsonMapper.builder().build();

    @Test
    void theFirstCallAnswerCarriesVerdictScoresCodesAndVersionsButNoTextOrEvidence() {
        DecisionRecord record = Decisions.blocked("client-a");

        String body = json.writeValueAsString(DecisionResponse.of(StoredDecision.of(record)));

        assertThat(body)
                .contains("\"decisionId\":\"" + record.id() + "\"")
                .contains("\"verdict\":\"BLOCK\"")
                .contains("\"confidence\":1.0")
                .contains("\"categories\":[{\"category\":\"PROFANITY\",\"score\":1.0,\"severity\":\"HIGH\"},"
                        + "{\"category\":\"HATE_SPEECH\",\"score\":0.0,\"severity\":\"NONE\"},")
                .contains("\"reasonCodes\":[\"CATEGORY_THRESHOLD\"]")
                .contains("\"recommendedAction\":\"NONE\"")
                .contains("\"versions\":{\"lexicon\":3,\"model\":\"none\",\"policy\":1}")
                .doesNotContain("rationale")
                .doesNotContain("zzb")
                .doesNotContain("LEX-")
                .doesNotContain("client-a");
    }

    @Test
    void recommendedActionFollowsTheVerdict() {
        StoredDecision review = StoredDecision.of(Decisions.review("client-a"));

        assertThat(DecisionResponse.of(review).recommendedAction()).isEqualTo(RecommendedAction.DEEP_REVIEW);
        assertThat(DecisionResponse.of(review, DecisionVerdict.ESCALATED, "Sent to a person.")
                        .recommendedAction())
                .isEqualTo(RecommendedAction.HUMAN_REVIEW);
        assertThat(DecisionResponse.of(review, DecisionVerdict.ALLOW, "Benign.").recommendedAction())
                .isEqualTo(RecommendedAction.NONE);
    }

    @Test
    void aDeepReviewAnswerCarriesItsRationale() {
        StoredDecision review = StoredDecision.of(Decisions.review("client-a"));

        String body = json.writeValueAsString(DecisionResponse.of(review, DecisionVerdict.ESCALATED, "Sent on."));

        assertThat(body).contains("\"verdict\":\"ESCALATED\"").contains("\"rationale\":\"Sent on.\"");
    }

    @Test
    void everyCoreVerdictHasAnApiVerdictOfTheSameName() {
        for (Verdict verdict : Verdict.values()) {
            assertThat(DecisionVerdict.of(verdict).name()).isEqualTo(verdict.name());
        }
    }
}
