package za.co.screenwise.app.screening;

import static org.assertj.core.api.Assertions.assertThat;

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
import org.junit.jupiter.api.Test;
import za.co.screenwise.app.decision.DecisionFixture;
import za.co.screenwise.app.decision.DecisionResponse;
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
    private final ScreeningService service = new ScreeningService(
            new ScreeningEngine(new SnapshotBuilder(3).build()),
            new DecisionFixture().writer(),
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
}
