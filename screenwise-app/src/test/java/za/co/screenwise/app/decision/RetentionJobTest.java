package za.co.screenwise.app.decision;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.Test;

class RetentionJobTest {

    private static final String SALT = "a-salt-of-at-least-thirty-two-characters";
    private static final Instant NOW = Instant.parse("2026-09-26T02:30:00Z");
    private static final Duration PERIOD = Duration.ofDays(365);

    private final FakeRetentionStore store = new FakeRetentionStore();
    private final SimpleMeterRegistry meters = new SimpleMeterRegistry();

    private RetentionJob job(boolean enabled, int batchSize) {
        RetentionProperties properties = enabled
                ? new RetentionProperties(true, PERIOD, batchSize, SALT)
                : new RetentionProperties(false, null, batchSize, null);
        return new RetentionJob(properties, store, meters, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @Test
    void offByDefaultItTouchesNothing() {
        store.add(NOW.minus(Duration.ofDays(400)), "Riverbank Runners Club");

        job(false, 500).run();

        assertThat(store.cutoffs).isEmpty();
        assertThat(store.appealCutoffs).isEmpty();
        assertThat(store.rows.getFirst().hashed).isFalse();
    }

    @Test
    void onItClearsTheReasonsOfAppealsOlderThanThePeriodAfterHashing() {
        Instant old = NOW.minus(PERIOD).minusSeconds(1);
        Instant recent = NOW.minus(PERIOD).plusSeconds(1);
        store.appealReasons.addAll(List.of(old, recent));

        job(true, 500).run();

        assertThat(store.appealCutoffs).containsExactly(NOW.minus(PERIOD));
        assertThat(store.appealReasons).containsExactly(recent);
    }

    @Test
    void reasonsAreClearedEvenWhenHashingFailsAndEachFailureIsCounted() {
        store.add(NOW.minus(Duration.ofDays(400)), "Riverbank Runners Club");
        store.appealReasons.add(NOW.minus(Duration.ofDays(400)));
        store.fail = true;
        RetentionJob job = job(true, 500);

        job.run();

        assertThat(store.appealReasons).isEmpty();
        assertThat(meters.counter("screenwise.retention.failures").count()).isEqualTo(1.0);

        store.fail = false;
        store.failClearing = true;
        assertThatCode(job::run).doesNotThrowAnyException();
        assertThat(store.rows.getFirst().hashed).isTrue();
        assertThat(meters.counter("screenwise.retention.failures").count()).isEqualTo(2.0);
    }

    @Test
    void onItHashesOriginalTextOlderThanThePeriodAndLeavesTheRest() {
        FakeRetentionStore.Row old = store.add(NOW.minus(PERIOD).minusSeconds(1), "Riverbank Runners Club");
        FakeRetentionStore.Row recent = store.add(NOW.minus(PERIOD).plusSeconds(1), "Hillside Readers");

        job(true, 500).run();

        assertThat(store.cutoffs).containsExactly(NOW.minus(PERIOD));
        assertThat(old.originalText).isEqualTo(new TextHasher(SALT).hash("Riverbank Runners Club"));
        assertThat(old.normalisedText).isEqualTo("riverbank runners club");
        assertThat(recent.originalText).isEqualTo("Hillside Readers");
        assertThat(meters.counter("screenwise.retention.hashed").count()).isEqualTo(1.0);
    }

    @Test
    void itWorksInBatchesUntilABatchComesBackShort() {
        for (int i = 0; i < 5; i++) {
            store.add(NOW.minus(Duration.ofDays(400)), "Group " + i);
        }

        job(true, 2).run();

        assertThat(store.limits).containsExactly(2, 2, 2);
        assertThat(store.rows).allSatisfy(row -> assertThat(row.hashed).isTrue());
        assertThat(meters.counter("screenwise.retention.hashed").count()).isEqualTo(5.0);
    }

    @Test
    void aSecondRunFindsNothingLeftToHash() {
        store.add(NOW.minus(Duration.ofDays(400)), "Riverbank Runners Club");
        RetentionJob job = job(true, 500);
        job.run();
        String once = store.rows.getFirst().originalText;

        job.run();

        assertThat(store.rows.getFirst().originalText).isEqualTo(once);
        assertThat(meters.counter("screenwise.retention.hashed").count()).isEqualTo(1.0);
    }

    @Test
    void aFailureIsCountedAndDoesNotEscapeSoTheNextRunTriesAgain() {
        store.add(NOW.minus(Duration.ofDays(400)), "Riverbank Runners Club");
        store.fail = true;
        RetentionJob job = job(true, 500);

        assertThatCode(job::run).doesNotThrowAnyException();
        assertThat(meters.counter("screenwise.retention.failures").count()).isEqualTo(1.0);

        store.fail = false;
        job.run();
        assertThat(store.rows.getFirst().hashed).isTrue();
    }
}
