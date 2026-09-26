package za.co.screenwise.app.decision;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;

class PartitionMaintenanceTest {

    private final FakeDecisionRepository repository = new FakeDecisionRepository();
    private final SimpleMeterRegistry meters = new SimpleMeterRegistry();

    private PartitionMaintenance at(String instant) {
        return new PartitionMaintenance(repository, meters, Clock.fixed(Instant.parse(instant), ZoneOffset.UTC));
    }

    @Test
    void ensuresThePartitionsForTodayInUtc() {
        // Already the 1st of October in Johannesburg, still September in UTC: partitions follow UTC.
        at("2026-09-30T23:30:00Z").run();

        assertThat(repository.partitionDays).containsExactly(LocalDate.parse("2026-09-30"));
    }

    @Test
    void aFailureIsCountedAndDoesNotEscapeSoTheNextRunTriesAgain() {
        repository.failPartitions = true;
        PartitionMaintenance maintenance = at("2026-09-26T00:17:00Z");

        assertThatCode(maintenance::run).doesNotThrowAnyException();
        assertThat(meters.counter("screenwise.partitions.failures").count()).isEqualTo(1.0);

        repository.failPartitions = false;
        maintenance.run();
        assertThat(repository.partitionDays).containsExactly(LocalDate.parse("2026-09-26"));
    }
}
