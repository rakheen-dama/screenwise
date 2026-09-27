package za.co.screenwise.app.screening;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.jdbc.autoconfigure.DataSourceProperties;
import org.springframework.jdbc.datasource.SimpleDriverDataSource;
import za.co.screenwise.app.lexicon.SnapshotData;
import za.co.screenwise.app.lexicon.SnapshotSource;
import za.co.screenwise.app.lexicon.SnapshotVersion;
import za.co.screenwise.core.policy.PolicyProfile;

/** The poll is the fallback when the listener cannot connect; LISTEN/NOTIFY itself is proven on prof-test. */
class SnapshotRefreshTest {

    private final VersionedSource source = new VersionedSource();
    private final MeterRegistry meters = new SimpleMeterRegistry();
    private final SnapshotReloader reloader = SnapshotReloader.loadInitial(
            source, Clock.fixed(Instant.parse("2026-09-25T10:00:00Z"), ZoneOffset.UTC), meters);
    private final DataSource unreachable = mock(DataSource.class);
    private final SnapshotRefresh refresh = new SnapshotRefresh(
            reloader,
            new SnapshotProperties(Duration.ofMillis(20), Duration.ofMillis(20), Duration.ofMillis(40), false),
            unreachable,
            meters);

    SnapshotRefreshTest() throws SQLException {
        when(unreachable.getConnection()).thenThrow(new SQLException("connection refused"));
    }

    @AfterEach
    void stop() {
        refresh.stop();
    }

    @Test
    void thePollReloadsAChangedVersionWhileTheListenerCannotConnect() {
        refresh.start();
        assertThat(refresh.isRunning()).isTrue();

        source.version = 5;

        await().atMost(Duration.ofSeconds(5))
                .untilAsserted(() ->
                        assertThat(reloader.engine().current().lexiconVersion()).isEqualTo(5));
    }

    @Test
    void theListenerKeepsReconnectingWithBackoffWhileTheDatabaseIsAway() {
        refresh.start();

        await().atMost(Duration.ofSeconds(5))
                .untilAsserted(() -> assertThat(meters.counter("screenwise.snapshot.listener.reconnects")
                                .count())
                        .isGreaterThanOrEqualTo(3.0));
    }

    @Test
    void theListenersOwnDataSourceCopiesTheUrlAndCredentialsAndSetsASocketTimeout() {
        DataSourceProperties properties = new DataSourceProperties();
        properties.setUrl("jdbc:postgresql://db:5432/screenwise");
        properties.setUsername("screenwise");
        properties.setPassword("secret");

        SimpleDriverDataSource listener = SnapshotRefresh.listenerDataSource(properties, Duration.ofSeconds(60));

        assertThat(listener.getUrl()).isEqualTo("jdbc:postgresql://db:5432/screenwise");
        assertThat(listener.getUsername()).isEqualTo("screenwise");
        assertThat(listener.getPassword()).isEqualTo("secret");
        assertThat(listener.getConnectionProperties())
                .containsEntry("socketTimeout", "30")
                .containsEntry("tcpKeepAlive", "true");
        assertThat(SnapshotRefresh.listenerDataSource(properties, Duration.ofSeconds(1))
                        .getConnectionProperties())
                .containsEntry("socketTimeout", "2");
    }

    @Test
    void stopEndsReloadsAndCanBeCalledTwice() {
        refresh.start();

        refresh.stop();
        refresh.stop();

        assertThat(refresh.isRunning()).isFalse();
    }

    private static final class VersionedSource implements SnapshotSource {

        volatile long version = 1;

        @Override
        public SnapshotVersion currentVersion() {
            return load().version();
        }

        @Override
        public SnapshotData load() {
            return new SnapshotData(version, List.of(), List.of(), List.of(), PolicyProfile.builtIn());
        }
    }
}
