package za.co.screenwise.app.decision;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Clock;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import za.co.screenwise.app.platform.StandaloneMvc;
import za.co.screenwise.app.security.ClientId;

class AppealControllerTest {

    private final FakeDecisionRepository repository = new FakeDecisionRepository();
    private final DecisionWriter writer = new DecisionWriter(
            repository,
            Decisions.writerProperties(10, 10),
            new SimpleMeterRegistry(),
            Clock.fixed(Decisions.AT, ZoneOffset.UTC));
    private final FakeAppealStore store = new FakeAppealStore();
    private final MockMvc mvc =
            StandaloneMvc.of(new AppealController(new AppealService(new DecisionLookup(writer, repository), store)));

    private DecisionRecord stored() {
        DecisionRecord decision = Decisions.blocked("client-a");
        writer.submit(decision);
        writer.drainOnce();
        return decision;
    }

    @Test
    void anAppealWithAReasonIs202WithTheQueuedItemAndNeverEchoesTheReason() throws Exception {
        DecisionRecord decision = stored();

        mvc.perform(post("/v1/decisions/{id}/appeal", decision.id())
                        .requestAttr(ClientId.ATTRIBUTE, new ClientId("client-a"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"zzbadword is our surname\"}"))
                .andExpect(status().isAccepted())
                .andExpect(
                        jsonPath("$.appealId").value(store.rows.getFirst().id().toString()))
                .andExpect(jsonPath("$.decisionId").value(decision.id().toString()))
                .andExpect(jsonPath("$.status").value("OPEN"))
                .andExpect(content().string(not(containsString("zzbadword"))));
        assertThat(store.rows)
                .singleElement()
                .extracting(FakeAppealStore.Row::reason)
                .isEqualTo("zzbadword is our surname");
    }

    @Test
    void anAppealWithoutABodyIs202() throws Exception {
        DecisionRecord decision = stored();

        mvc.perform(post("/v1/decisions/{id}/appeal", decision.id())
                        .requestAttr(ClientId.ATTRIBUTE, new ClientId("client-a")))
                .andExpect(status().isAccepted());
        assertThat(store.rows)
                .singleElement()
                .extracting(FakeAppealStore.Row::reason)
                .isNull();
    }

    @Test
    void aBodyThatIsNotJsonIs415() throws Exception {
        DecisionRecord decision = stored();

        mvc.perform(post("/v1/decisions/{id}/appeal", decision.id())
                        .requestAttr(ClientId.ATTRIBUTE, new ClientId("client-a"))
                        .contentType(MediaType.TEXT_PLAIN)
                        .content("zzbadword"))
                .andExpect(status().isUnsupportedMediaType());
        assertThat(store.rows).isEmpty();
    }

    @Test
    void anotherClientsDecisionIs404AsProblemDetails() throws Exception {
        DecisionRecord decision = stored();

        mvc.perform(post("/v1/decisions/{id}/appeal", decision.id())
                        .requestAttr(ClientId.ATTRIBUTE, new ClientId("client-b")))
                .andExpect(status().isNotFound())
                .andExpect(content().contentType("application/problem+json"))
                .andExpect(jsonPath("$.detail").value("No decision with that id."));
    }

    @Test
    void anOverlongReasonIs400WithoutEchoingIt() throws Exception {
        DecisionRecord decision = stored();

        mvc.perform(post("/v1/decisions/{id}/appeal", decision.id())
                        .requestAttr(ClientId.ATTRIBUTE, new ClientId("client-a"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"" + "zzbadword ".repeat(60) + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("reason must be at most 500 code points."))
                .andExpect(content().string(not(containsString("zzbadword"))));
    }
}
