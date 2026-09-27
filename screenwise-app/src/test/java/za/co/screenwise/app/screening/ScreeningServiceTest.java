package za.co.screenwise.app.screening;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.micrometer.common.KeyValue;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationHandler;
import io.micrometer.observation.ObservationRegistry;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import za.co.screenwise.app.decision.DecisionFixture;
import za.co.screenwise.app.decision.DecisionResponse;
import za.co.screenwise.app.platform.ApiProblem;
import za.co.screenwise.app.platform.Redacted;
import za.co.screenwise.app.security.ClientId;
import za.co.screenwise.core.ScreeningEngine;
import za.co.screenwise.core.SnapshotBuilder;

/** What the first call leaves behind besides its answer: metrics and the span's decision id. */
class ScreeningServiceTest {

    private static final ClientId CLIENT = new ClientId("client-a");
    private static final String TEXT = "zzmarker plonk";

    private final SimpleMeterRegistry meters = new SimpleMeterRegistry();
    private final ObservationRegistry observations = ObservationRegistry.create();
    private final List<Observation.Context> stopped = new ArrayList<>();
    private final DecisionFixture decisions = new DecisionFixture(3);
    private final ScreeningService service = new ScreeningService(
            new ScreeningEngine(new SnapshotBuilder(3).build()),
            ResultCaches.small(),
            decisions.writer(),
            Clock.fixed(Instant.parse("2026-09-26T08:00:00Z"), ZoneOffset.UTC),
            new ScreeningMetrics(meters),
            observations);

    ScreeningServiceTest() {
        observations.observationConfig().observationHandler(new ObservationHandler<>() {
            @Override
            public boolean supportsContext(Observation.Context context) {
                return true;
            }

            @Override
            public void onStop(Observation.Context context) {
                stopped.add(context);
            }
        });
    }

    private DecisionResponse screen() {
        return service.screen(CLIENT, new ScreenRequestBody(Redacted.of(TEXT), "GROUP_NAME", null, null, null));
    }

    /** Screens inside an observation standing in for the HTTP server's, and returns what it carried. */
    private Observation.Context screenInsideRequest(List<DecisionResponse> responses) {
        Observation.createNotStarted("http.server.requests", observations).observe(() -> responses.add(screen()));
        return stopped.getLast();
    }

    @Test
    void theDecisionIdGoesOnTheRequestSpanAsItsOnlyAddedAttributeAndNeverOnAMetric() {
        List<DecisionResponse> responses = new ArrayList<>();
        Observation.Context context = screenInsideRequest(responses);

        assertThat(context.getHighCardinalityKeyValues())
                .containsExactly(KeyValue.of(
                        "screenwise.decision.id",
                        responses.getFirst().decisionId().toString()));
        assertThat(context.getLowCardinalityKeyValues()).isEmpty();
    }

    @Test
    void noAttributeValueCarriesTheText() {
        Observation.Context context = screenInsideRequest(new ArrayList<>());

        assertThat(context.getAllKeyValues())
                .allSatisfy(keyValue -> assertThat(keyValue.getValue()).doesNotContain("zzmarker"));
    }

    @Test
    void screeningOutsideAnyObservationStillAnswers() {
        assertThat(screen().decisionId()).isNotNull();
        assertThat(stopped).isEmpty();
    }

    @Test
    void eachDecisionIsTimedAndCountedByVerdict() {
        DecisionResponse response = screen();

        assertThat(meters.get("screenwise.screen.engine").timer().count()).isEqualTo(1);
        assertThat(meters.get("screenwise.screen.decisions")
                        .tags("verdict", response.verdict().name())
                        .counter()
                        .count())
                .isEqualTo(1);
    }

    private DecisionResponse screen(String text, @Nullable String clientRef) {
        return service.screen(CLIENT, new ScreenRequestBody(Redacted.of(text), "GROUP_NAME", null, clientRef, null));
    }

    @Test
    void aReplayWithTheSameClientRefAndTextGetsTheSameDecisionAndIsQueuedOnce() {
        DecisionResponse first = screen("Riverbank Runners", "grp-1");
        DecisionResponse replay = screen("RIVERBANK RUNNERS", "grp-1");

        assertThat(replay.decisionId()).isEqualTo(first.decisionId());
        assertThat(replay).isEqualTo(first);
        assertThat(decisions.queued()).isEqualTo(1);
        assertThat(decisions.pending(first.decisionId()))
                .hasValueSatisfying(decision -> assertThat(decision.clientRef()).contains("grp-1"));
    }

    @Test
    void anotherTextOrAnotherClientRefGetsAnotherDecision() {
        DecisionResponse first = screen("Riverbank Runners", "grp-1");

        assertThat(screen("Riverbank Rowers", "grp-1").decisionId()).isNotEqualTo(first.decisionId());
        assertThat(screen("Riverbank Runners", "grp-2").decisionId()).isNotEqualTo(first.decisionId());
    }

    @Test
    void withoutAClientRefEveryCallIsANewDecisionWithTheSameAnswer() {
        DecisionResponse first = screen("Riverbank Runners", null);
        DecisionResponse second = screen("Riverbank Runners", null);

        assertThat(second.decisionId()).isNotEqualTo(first.decisionId());
        assertThat(second.verdict()).isEqualTo(first.verdict());
        assertThat(second.versions()).isEqualTo(first.versions());
        assertThat(decisions.queued()).isEqualTo(2);
    }

    @Test
    void aClientRefWithAControlCharacterIs400BeforeAnythingIsQueued() {
        assertThatThrownBy(() -> screen("Riverbank Runners", "grp\u00001"))
                .isInstanceOfSatisfying(ApiProblem.class, problem -> {
                    assertThat(problem.status()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(problem.getMessage()).isEqualTo("clientRef must not contain control characters.");
                });
        assertThatThrownBy(() -> screen("Riverbank Runners", "grp\uD800"))
                .isInstanceOfSatisfying(
                        ApiProblem.class,
                        problem -> assertThat(problem.getMessage())
                                .isEqualTo("clientRef must not contain unpaired surrogates."));
        assertThat(decisions.queued()).isZero();
    }

    @Test
    void aFullQueueIs503WithRetryAfterSoNoDecisionIsAnsweredWithoutARecord() {
        for (int i = 0; i < 3; i++) {
            screen("Riverbank Runners", null);
        }

        assertThatThrownBy(() -> screen("Riverbank Runners", null))
                .isInstanceOfSatisfying(ApiProblem.class, problem -> {
                    assertThat(problem.status()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
                    assertThat(problem.retryAfter()).contains(ScreeningService.QUEUE_FULL_RETRY_AFTER);
                });
        assertThat(decisions.queued()).isEqualTo(3);
    }
}
