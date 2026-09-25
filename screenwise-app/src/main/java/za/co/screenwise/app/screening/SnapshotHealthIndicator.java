package za.co.screenwise.app.screening;

import org.springframework.boot.health.contributor.Health;
import org.springframework.boot.health.contributor.HealthIndicator;
import org.springframework.stereotype.Component;
import za.co.screenwise.core.EngineSnapshot;
import za.co.screenwise.core.ScreeningEngine;

/**
 * Part of readiness. The application does not start without a snapshot, so this is UP whenever it
 * can answer; its value is the detail. A failed reload shows as {@code state: DEGRADED} rather than
 * DOWN: the previous snapshot is still valid, and every instance fails the same bad data at once, so
 * DOWN would take the whole service out of traffic over a problem that does not affect answers.
 */
@Component("snapshot")
class SnapshotHealthIndicator implements HealthIndicator {

    private final SnapshotReloader reloader;
    private final ScreeningEngine engine;

    SnapshotHealthIndicator(SnapshotReloader reloader, ScreeningEngine engine) {
        this.reloader = reloader;
        this.engine = engine;
    }

    @Override
    public Health health() {
        SnapshotReloader.Status status = reloader.status();
        EngineSnapshot snapshot = engine.current();
        Health.Builder health = Health.up()
                .withDetail("state", status.state().name())
                .withDetail("lexiconVersion", snapshot.lexiconVersion())
                .withDetail("modelVersion", snapshot.model().version());
        status.lastFailure().ifPresent(failure -> health.withDetail("lastFailure", failure));
        return health.build();
    }
}
