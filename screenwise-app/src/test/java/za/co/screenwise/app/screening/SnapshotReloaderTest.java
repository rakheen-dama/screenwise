package za.co.screenwise.app.screening;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import za.co.screenwise.app.lexicon.SnapshotData;
import za.co.screenwise.app.lexicon.SnapshotSource;
import za.co.screenwise.app.screening.SnapshotReloader.State;
import za.co.screenwise.core.EngineSnapshot;
import za.co.screenwise.core.ScreeningEngine;
import za.co.screenwise.core.data.EntryStatus;
import za.co.screenwise.core.data.LexiconEntry;
import za.co.screenwise.core.data.MatchMode;
import za.co.screenwise.core.engine.ScreeningRequest;
import za.co.screenwise.core.engine.TextType;
import za.co.screenwise.core.engine.Verdict;
import za.co.screenwise.core.taxonomy.Category;
import za.co.screenwise.core.taxonomy.Severity;

class SnapshotReloaderTest {

    private static final Instant T0 = Instant.parse("2026-09-25T10:00:00Z");
    private static final Clock CLOCK = Clock.fixed(T0, ZoneOffset.UTC);

    private final FakeSource source = new FakeSource();

    private static SnapshotData data(long version, LexiconEntry... entries) {
        return new SnapshotData(version, List.of(entries), List.of(), List.of());
    }

    private static LexiconEntry badword() {
        return new LexiconEntry(
                "LEX-zz-0001",
                "zzbadword",
                List.of(),
                List.of("en"),
                Category.PROFANITY,
                Optional.empty(),
                Severity.HIGH,
                MatchMode.WHOLE_WORD,
                0,
                List.of(),
                EntryStatus.ACTIVE,
                "synthetic fixture",
                "");
    }

    private static Verdict screen(ScreeningEngine engine, String text) {
        return engine.screen(new ScreeningRequest(text, TextType.GROUP_NAME, "default"))
                .verdict();
    }

    @Test
    void theInitialLoadServesTheSourcesDataAtItsVersion() {
        source.data = data(2, badword());

        SnapshotReloader reloader = SnapshotReloader.loadInitial(source, CLOCK);

        assertThat(reloader.engine().current().lexiconVersion()).isEqualTo(2);
        assertThat(screen(reloader.engine(), "zzbadword club")).isEqualTo(Verdict.BLOCK);
        assertThat(reloader.status()).isEqualTo(new SnapshotReloader.Status(2, State.CURRENT, T0, Optional.empty()));
    }

    @Test
    void aFailedInitialLoadFailsStartUp() {
        source.failLoad = true;

        assertThatThrownBy(() -> SnapshotReloader.loadInitial(source, CLOCK))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("database unavailable");
    }

    @Test
    void anUnchangedVersionDoesNotRebuild() {
        source.data = data(2);
        SnapshotReloader reloader = SnapshotReloader.loadInitial(source, CLOCK);
        EngineSnapshot before = reloader.engine().current();

        reloader.reloadIfChanged();

        assertThat(reloader.engine().current()).isSameAs(before);
        assertThat(source.loads).isEqualTo(1);
    }

    @Test
    void aNewerVersionIsBuiltAndSwappedIn() {
        source.data = data(2);
        SnapshotReloader reloader = SnapshotReloader.loadInitial(source, CLOCK);
        assertThat(screen(reloader.engine(), "zzbadword club")).isNotEqualTo(Verdict.BLOCK);

        source.data = data(3, badword());
        reloader.reloadIfChanged();

        assertThat(reloader.engine().current().lexiconVersion()).isEqualTo(3);
        assertThat(screen(reloader.engine(), "zzbadword club")).isEqualTo(Verdict.BLOCK);
        assertThat(reloader.status().state()).isEqualTo(State.CURRENT);
    }

    @Test
    void theLoadedVersionIsTheOneTheLoadReturnedNotTheOneTheCheckSaw() {
        source.data = data(2);
        SnapshotReloader reloader = SnapshotReloader.loadInitial(source, CLOCK);

        // Version 3 was current at the check; 4 landed before the load read its rows.
        source.data = data(4);
        source.versionOverride = 3L;
        reloader.reloadIfChanged();

        assertThat(reloader.status().lexiconVersion()).isEqualTo(4);
        assertThat(reloader.engine().current().lexiconVersion()).isEqualTo(4);
    }

    @Test
    void aFailedRebuildKeepsTheOldSnapshotAndDegrades() {
        source.data = data(2, badword());
        SnapshotReloader reloader = SnapshotReloader.loadInitial(source, CLOCK);
        EngineSnapshot before = reloader.engine().current();

        source.data = data(3);
        source.failLoad = true;
        reloader.reloadIfChanged();

        assertThat(reloader.engine().current()).isSameAs(before);
        assertThat(screen(reloader.engine(), "zzbadword club")).isEqualTo(Verdict.BLOCK);
        assertThat(reloader.status())
                .isEqualTo(new SnapshotReloader.Status(
                        2, State.DEGRADED, T0, Optional.of(IllegalStateException.class.getName())));
    }

    @Test
    void aFailedVersionCheckDegradesToo() {
        source.data = data(2);
        SnapshotReloader reloader = SnapshotReloader.loadInitial(source, CLOCK);

        source.failVersion = true;
        reloader.reloadIfChanged();

        assertThat(reloader.status().state()).isEqualTo(State.DEGRADED);
        assertThat(reloader.status().lexiconVersion()).isEqualTo(2);
    }

    @Test
    void aFailedVersionIsRetriedAndSuccessClearsTheDegradedState() {
        source.data = data(2);
        SnapshotReloader reloader = SnapshotReloader.loadInitial(source, CLOCK);
        source.data = data(3, badword());
        source.failLoad = true;
        reloader.reloadIfChanged();

        source.failLoad = false;
        reloader.reloadIfChanged();

        assertThat(reloader.status()).isEqualTo(new SnapshotReloader.Status(3, State.CURRENT, T0, Optional.empty()));
        assertThat(screen(reloader.engine(), "zzbadword club")).isEqualTo(Verdict.BLOCK);
    }

    @Test
    void theDatabaseComingBackAtTheLoadedVersionClearsTheDegradedState() {
        source.data = data(2);
        SnapshotReloader reloader = SnapshotReloader.loadInitial(source, CLOCK);
        source.failVersion = true;
        reloader.reloadIfChanged();

        source.failVersion = false;
        reloader.reloadIfChanged();

        assertThat(reloader.status().state()).isEqualTo(State.CURRENT);
        assertThat(source.loads).isEqualTo(1);
    }

    /** Serves {@code data}; can fail the version check or the load. */
    private static final class FakeSource implements SnapshotSource {

        SnapshotData data = data(1);

        @Nullable
        Long versionOverride;

        boolean failVersion;
        boolean failLoad;
        int loads;

        @Override
        public long currentVersion() {
            if (failVersion) {
                throw new IllegalStateException("database unavailable");
            }
            return versionOverride != null ? versionOverride : data.lexiconVersion();
        }

        @Override
        public SnapshotData load() {
            if (failLoad) {
                throw new IllegalStateException("database unavailable");
            }
            loads++;
            return data;
        }
    }
}
