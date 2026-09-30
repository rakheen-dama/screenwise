package za.co.screenwise.app.decision;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;
import za.co.screenwise.core.engine.Verdict;

class DecisionResponseTest {

    private static final Instant DEEP_AT = Decisions.AT.plusSeconds(5);
    private static final Instant HUMAN_AT = Decisions.AT.plusSeconds(3600);

    private final JsonMapper json = JsonMapper.builder().build();

    @Test
    void theCurrentStateBeforeAnyReviewIsTheFirstCallsVerdictFromTheScreenStage() {
        StoredDecision review = StoredDecision.of(Decisions.review("client-a"));

        DecisionResponse current = DecisionResponse.current(review, LaterStages.NONE);

        assertThat(current.verdict()).isEqualTo(DecisionVerdict.REVIEW);
        assertThat(current.recommendedAction()).isEqualTo(RecommendedAction.DEEP_REVIEW);
        assertThat(current.rationale()).isNull();
        assertThat(current.outcome()).isEqualTo(new DecisionOutcome(DecisionStage.SCREEN, Decisions.AT));
        assertThat(current.categories()).isEqualTo(DecisionResponse.of(review).categories());
    }

    @Test
    void afterAnEscalatingDeepReviewTheCurrentStateAwaitsAHuman() {
        StoredDecision review = StoredDecision.of(Decisions.review("client-a"));
        LaterStages later = new LaterStages(
                Optional.of(new StageVerdict(DecisionVerdict.ESCALATED, "Sent on.", DEEP_AT)), Optional.empty());

        DecisionResponse current = DecisionResponse.current(review, later);

        assertThat(current.verdict()).isEqualTo(DecisionVerdict.ESCALATED);
        assertThat(current.recommendedAction()).isEqualTo(RecommendedAction.HUMAN_REVIEW);
        assertThat(current.rationale()).isEqualTo("Sent on.");
        assertThat(current.outcome()).isEqualTo(new DecisionOutcome(DecisionStage.DEEP_REVIEW, DEEP_AT));
    }

    @Test
    void afterAHumanVerdictTheCurrentStateIsFinalAndKeepsDeepReviewsRationaleAsHistory() {
        StoredDecision review = StoredDecision.of(Decisions.review("client-a"));
        LaterStages later = new LaterStages(
                Optional.of(new StageVerdict(DecisionVerdict.ESCALATED, "Sent on.", DEEP_AT)),
                Optional.of(new StageVerdict(DecisionVerdict.ALLOW, null, HUMAN_AT)));

        DecisionResponse current = DecisionResponse.current(review, later);

        assertThat(current.verdict()).isEqualTo(DecisionVerdict.ALLOW);
        assertThat(current.recommendedAction()).isEqualTo(RecommendedAction.NONE);
        assertThat(current.rationale()).isEqualTo("Sent on.");
        assertThat(current.outcome()).isEqualTo(new DecisionOutcome(DecisionStage.HUMAN_REVIEW, HUMAN_AT));
        // The evidence stays the first call's: reason codes and scores are what the engine found.
        assertThat(current.reasonCodes()).isEqualTo(review.reasonCodes());
        assertThat(current.confidence()).isEqualTo(review.confidence());
    }

    @Test
    void aHumanVerdictOnAnAppealedDecisionOverridesTheFirstCallWithoutDeepReview() {
        StoredDecision blocked = StoredDecision.of(Decisions.blocked("client-a"));
        LaterStages later =
                new LaterStages(Optional.empty(), Optional.of(new StageVerdict(DecisionVerdict.ALLOW, null, HUMAN_AT)));

        DecisionResponse current = DecisionResponse.current(blocked, later);

        assertThat(current.verdict()).isEqualTo(DecisionVerdict.ALLOW);
        assertThat(current.recommendedAction()).isEqualTo(RecommendedAction.NONE);
        assertThat(current.rationale()).isNull();
        assertThat(current.outcome()).isEqualTo(new DecisionOutcome(DecisionStage.HUMAN_REVIEW, HUMAN_AT));
    }

    @Test
    void theCurrentStateCarriesTheOutcomeAsAStageAndAnIsoInstant() {
        StoredDecision review = StoredDecision.of(Decisions.review("client-a"));
        LaterStages later =
                new LaterStages(Optional.empty(), Optional.of(new StageVerdict(DecisionVerdict.BLOCK, null, HUMAN_AT)));

        String body = json.writeValueAsString(DecisionResponse.current(review, later));

        assertThat(body)
                .contains("\"verdict\":\"BLOCK\"")
                .contains("\"recommendedAction\":\"NONE\"")
                .contains("\"outcome\":{\"stage\":\"HUMAN_REVIEW\",\"decidedAt\":\"2026-09-25T11:15:30Z\"}");
    }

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
                .doesNotContain("outcome")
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
