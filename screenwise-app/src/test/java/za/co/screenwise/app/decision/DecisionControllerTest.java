package za.co.screenwise.app.decision;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Clock;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import za.co.screenwise.app.platform.StandaloneMvc;
import za.co.screenwise.app.security.ClientId;

class DecisionControllerTest {

    private final FakeDecisionRepository repository = new FakeDecisionRepository();
    private final DecisionWriter writer = new DecisionWriter(
            repository,
            Decisions.writerProperties(10, 10),
            new SimpleMeterRegistry(),
            Clock.fixed(Decisions.AT, ZoneOffset.UTC));
    private final MockMvc mvc = StandaloneMvc.of(new DecisionController(new DecisionLookup(writer, repository)));

    @Test
    void returnsTheClientsDecision() throws Exception {
        DecisionRecord decision = Decisions.blocked("client-a");
        writer.submit(decision);

        mvc.perform(get("/v1/decisions/{id}", decision.id()).requestAttr(ClientId.ATTRIBUTE, new ClientId("client-a")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.decisionId").value(decision.id().toString()))
                .andExpect(jsonPath("$.verdict").value("BLOCK"))
                .andExpect(content().string(not(containsString("zzb"))));
    }

    @Test
    void aDecisionAHumanHasDecidedReportsTheHumanOutcomeWithNothingLeftToDo() throws Exception {
        DecisionRecord decision = Decisions.review("client-a");
        writer.submit(decision);
        writer.drainOnce();
        repository.laterStages.put(
                decision.id(),
                new LaterStages(
                        Optional.of(
                                new StageVerdict(DecisionVerdict.ESCALATED, "Sent on.", Decisions.AT.plusSeconds(5))),
                        Optional.of(new StageVerdict(DecisionVerdict.BLOCK, null, Decisions.AT.plusSeconds(3600)))));

        mvc.perform(get("/v1/decisions/{id}", decision.id()).requestAttr(ClientId.ATTRIBUTE, new ClientId("client-a")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.verdict").value("BLOCK"))
                .andExpect(jsonPath("$.recommendedAction").value("NONE"))
                .andExpect(jsonPath("$.rationale").value("Sent on."))
                .andExpect(jsonPath("$.outcome.stage").value("HUMAN_REVIEW"))
                .andExpect(jsonPath("$.outcome.decidedAt").value("2026-09-25T11:15:30Z"));
    }

    @Test
    void aPendingDecisionReportsTheScreenStage() throws Exception {
        DecisionRecord decision = Decisions.review("client-a");
        writer.submit(decision);

        mvc.perform(get("/v1/decisions/{id}", decision.id()).requestAttr(ClientId.ATTRIBUTE, new ClientId("client-a")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.verdict").value("REVIEW"))
                .andExpect(jsonPath("$.recommendedAction").value("DEEP_REVIEW"))
                .andExpect(jsonPath("$.outcome.stage").value("SCREEN"))
                .andExpect(jsonPath("$.outcome.decidedAt").value("2026-09-25T10:15:30Z"));
    }

    @Test
    void anotherClientsDecisionIs404() throws Exception {
        DecisionRecord decision = Decisions.blocked("client-a");
        writer.submit(decision);

        mvc.perform(get("/v1/decisions/{id}", decision.id()).requestAttr(ClientId.ATTRIBUTE, new ClientId("client-b")))
                .andExpect(status().isNotFound())
                .andExpect(content().contentType("application/problem+json"))
                .andExpect(jsonPath("$.detail").value("No decision with that id."));
    }

    @Test
    void anUnknownDecisionIs404() throws Exception {
        mvc.perform(get("/v1/decisions/{id}", UUID.randomUUID())
                        .requestAttr(ClientId.ATTRIBUTE, new ClientId("client-a")))
                .andExpect(status().isNotFound());
    }

    @Test
    void aMalformedIdIs400WithoutEchoingItInTheDetail() throws Exception {
        // The path appears only as RFC 9457's instance; screened text never travels in a path.
        mvc.perform(get("/v1/decisions/{id}", "zzbadword").requestAttr(ClientId.ATTRIBUTE, new ClientId("client-a")))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentType("application/problem+json"))
                .andExpect(jsonPath("$.detail").value("id has the wrong format."))
                .andExpect(jsonPath("$.instance").value("/v1/decisions/zzbadword"));
    }
}
