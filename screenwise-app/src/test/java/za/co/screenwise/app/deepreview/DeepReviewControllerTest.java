package za.co.screenwise.app.deepreview;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Clock;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import za.co.screenwise.app.decision.DecisionFixture;
import za.co.screenwise.app.decision.DecisionRecord;
import za.co.screenwise.app.platform.StandaloneMvc;
import za.co.screenwise.app.security.ClientId;

class DeepReviewControllerTest {

    private static final ClientId A = new ClientId("client-a");

    private final DecisionFixture decisions = new DecisionFixture();
    private final MockMvc mvc = StandaloneMvc.of(new DeepReviewController(new DeepReviewService(
            decisions.lookup(),
            new FakeDeepReviewRepository(),
            Optional.of(new FakeDeepReviewProvider()),
            Clock.systemUTC())));

    @Test
    void syncIsTheDefaultAndEscalatesThroughTheFake() throws Exception {
        DecisionRecord decision = decisions.submitReview(A.value());
        decisions.flush();

        mvc.perform(post("/v1/decisions/{id}/deep-review", decision.id()).requestAttr(ClientId.ATTRIBUTE, A))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.decisionId").value(decision.id().toString()))
                .andExpect(jsonPath("$.verdict").value("ESCALATED"))
                .andExpect(jsonPath("$.recommendedAction").value("HUMAN_REVIEW"))
                .andExpect(jsonPath("$.rationale").value(FakeDeepReviewProvider.RATIONALE))
                .andExpect(content().string(not(containsString("qwxv"))));
        mvc.perform(post("/v1/decisions/{id}/deep-review?mode=sync", decision.id())
                        .requestAttr(ClientId.ATTRIBUTE, A))
                .andExpect(status().isOk());
    }

    @Test
    void asyncIsNotAvailableYet() throws Exception {
        DecisionRecord decision = decisions.submitReview(A.value());
        decisions.flush();

        mvc.perform(post("/v1/decisions/{id}/deep-review?mode=async", decision.id())
                        .requestAttr(ClientId.ATTRIBUTE, A))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("mode must be sync; async deep review is not available yet."));
    }

    @Test
    void anUnknownDecisionIs404AndABlockIs409AsProblemDetails() throws Exception {
        DecisionRecord blocked = decisions.submitBlocked(A.value());
        decisions.flush();

        mvc.perform(post("/v1/decisions/{id}/deep-review", UUID.randomUUID()).requestAttr(ClientId.ATTRIBUTE, A))
                .andExpect(status().isNotFound())
                .andExpect(content().contentType("application/problem+json"));
        mvc.perform(post("/v1/decisions/{id}/deep-review", blocked.id()).requestAttr(ClientId.ATTRIBUTE, A))
                .andExpect(status().isConflict())
                .andExpect(content().contentType("application/problem+json"))
                .andExpect(jsonPath("$.detail").value("Only a REVIEW decision can be deep-reviewed."));
    }
}
