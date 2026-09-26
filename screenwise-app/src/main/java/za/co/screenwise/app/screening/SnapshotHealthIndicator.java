package za.co.screenwise.app.screening;

import org.springframework.boot.health.contributor.Health;
import org.springframework.boot.health.contributor.HealthIndicator;
import org.springframework.stereotype.Component;
import za.co.screenwise.core.EngineSnapshot;

/**
 * Part of readiness. DOWN while the served snapshot has no ACTIVE lexicon entries, unless
 * {@code screenwise.snapshot.allow-empty-lexicon}: with nothing to match, every input goes to
 * REVIEW, which settles nothing (owner, inbox 2026-09-25). It turns UP by itself once an import
 * is loaded. Otherwise UP; its value is the detail. A failed reload shows as {@code state: DEGRADED} rather than
 * DOWN: the previous snapshot is still valid, and every instance fails the same bad data at once, so
 * DOWN would take the whole service out of traffic over a problem that does not affect answers.
 */
@Component("snapshot")
class SnapshotHealthIndicator implements HealthIndicator {

    static final String EMPTY_LEXICON =
            "no ACTIVE lexicon entries; import data or set screenwise.snapshot.allow-empty-lexicon";

    private final SnapshotReloader reloader;
    private final boolean allowEmptyLexicon;

    SnapshotHealthIndicator(SnapshotReloader reloader, SnapshotProperties properties) {
        this.reloader = reloader;
        this.allowEmptyLexicon = properties.allowEmptyLexicon();
    }

    @Override
    public Health health() {
        SnapshotReloader.Status status = reloader.status();
        EngineSnapshot snapshot = reloader.engine().current();
        boolean empty = status.lexiconEntries() == 0;
        Health.Builder health = (empty && !allowEmptyLexicon ? Health.down() : Health.up())
                .withDetail("state", status.state().name())
                .withDetail("lexiconVersion", snapshot.lexiconVersion())
                .withDetail("lexiconEntries", status.lexiconEntries())
                .withDetail("modelVersion", snapshot.model().version());
        status.lastFailure().ifPresent(failure -> health.withDetail("lastFailure", failure));
        if (empty && !allowEmptyLexicon) {
            health.withDetail("reason", EMPTY_LEXICON);
        }
        return health.build();
    }
}
