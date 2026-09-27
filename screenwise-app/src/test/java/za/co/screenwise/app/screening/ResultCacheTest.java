package za.co.screenwise.app.screening;

import static org.assertj.core.api.Assertions.assertThat;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import za.co.screenwise.core.EngineSnapshot;
import za.co.screenwise.core.ModelScorer;
import za.co.screenwise.core.SnapshotBuilder;
import za.co.screenwise.core.engine.ScreeningRequest;
import za.co.screenwise.core.engine.ScreeningResult;
import za.co.screenwise.core.engine.Signal;
import za.co.screenwise.core.engine.TextType;
import za.co.screenwise.core.normalise.NormalisedText;
import za.co.screenwise.core.policy.PolicyProfile;

class ResultCacheTest {

    private static final ScreeningRequest REQUEST =
            new ScreeningRequest("Riverbank Runners", TextType.GROUP_NAME, "default");

    private final SimpleMeterRegistry meters = new SimpleMeterRegistry();
    private final ResultCache cache = new ResultCache(new ResultCacheProperties(100, Duration.ofMinutes(1)), meters);
    private final List<String> screened = new ArrayList<>();

    /** A snapshot whose model records every text the engine screens, so a cache hit is visible. */
    private EngineSnapshot snapshot(long lexiconVersion, String modelVersion) {
        return new SnapshotBuilder(lexiconVersion)
                .model(recordingModel(modelVersion))
                .build();
    }

    private ModelScorer recordingModel(String modelVersion) {
        return new ModelScorer() {
            @Override
            public String version() {
                return modelVersion;
            }

            @Override
            public List<Signal> score(List<NormalisedText> candidates) {
                screened.add(candidates.getFirst().text());
                return List.of();
            }
        };
    }

    @Test
    void aRepeatUnderTheSameVersionsIsServedFromTheCache() {
        EngineSnapshot snapshot = snapshot(3, "none");

        ScreeningResult first = cache.screen(snapshot, REQUEST);
        ScreeningResult second = cache.screen(snapshot, REQUEST);

        assertThat(second).isSameAs(first);
        assertThat(screened).hasSize(1);
        assertThat(meters.get("screenwise.result.cache.hits").functionCounter().count())
                .isEqualTo(1);
        assertThat(meters.get("screenwise.result.cache.misses")
                        .functionCounter()
                        .count())
                .isEqualTo(1);
        assertThat(meters.get("screenwise.result.cache.size").gauge().value()).isEqualTo(1);
    }

    @Test
    void entriesAreUnreachableAfterALexiconOrModelVersionChange() {
        ScreeningResult old = cache.screen(snapshot(3, "none"), REQUEST);

        ScreeningResult newLexicon = cache.screen(snapshot(4, "none"), REQUEST);
        ScreeningResult newModel = cache.screen(snapshot(4, "m-2"), REQUEST);

        assertThat(screened).hasSize(3);
        assertThat(newLexicon.versions().lexicon()).isEqualTo(4);
        assertThat(newModel.versions().model()).isEqualTo("m-2");
        assertThat(old.versions().lexicon()).isEqualTo(3);
    }

    @Test
    void entriesAreUnreachableAfterAPolicyVersionChange() {
        cache.screen(snapshot(3, "none"), REQUEST);
        PolicyProfile base = PolicyProfile.defaultProfile();
        PolicyProfile next = new PolicyProfile(
                base.name(), base.version() + 1, base.rules(), base.uncertainty(), base.verifiedOwners());
        EngineSnapshot newPolicy = new SnapshotBuilder(3)
                .profiles(List.of(next))
                .model(recordingModel("none"))
                .build();

        ScreeningResult result = cache.screen(newPolicy, REQUEST);

        assertThat(screened).hasSize(2);
        assertThat(result.versions().policy()).isEqualTo(next.version());
    }

    @Test
    void anotherSpellingOfTheSameNameIsScreenedAgain() {
        // Signals carry spans into the original text, so a result is never shared between spellings.
        EngineSnapshot snapshot = snapshot(3, "none");
        cache.screen(snapshot, REQUEST);

        cache.screen(snapshot, new ScreeningRequest("RIVERBANK RUNNERS", TextType.GROUP_NAME, "default"));

        assertThat(screened).hasSize(2);
    }

    @Test
    void theKeyNeverPrintsTheText() {
        assertThat(ResultCache.Key.of(snapshot(3, "none"), REQUEST).toString()).doesNotContain("Riverbank");
    }
}
