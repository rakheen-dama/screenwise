package za.co.screenwise.app.screening;

import java.util.Map;
import java.util.TreeMap;
import org.springframework.boot.actuate.info.Info;
import org.springframework.boot.actuate.info.InfoContributor;
import org.springframework.stereotype.Component;
import za.co.screenwise.core.EngineSnapshot;

/**
 * Adds the versions the engine serves to {@code /actuator/info}: {@code screenwise.versions} holds
 * the lexicon version, the model version and each policy profile's version, and
 * {@code screenwise.snapshot} the reload state: when the snapshot was loaded, when the source was
 * last checked and how long the last reload took. The failure class behind a DEGRADED state is in
 * the health endpoint only, whose details are not public.
 */
@Component
class SnapshotInfoContributor implements InfoContributor {

    private final SnapshotReloader reloader;

    SnapshotInfoContributor(SnapshotReloader reloader) {
        this.reloader = reloader;
    }

    @Override
    public void contribute(Info.Builder builder) {
        EngineSnapshot snapshot = reloader.engine().current();
        SnapshotReloader.Status status = reloader.status();
        Map<String, Long> policies = new TreeMap<>();
        snapshot.profiles().forEach((name, profile) -> policies.put(name, profile.version()));
        builder.withDetail(
                "screenwise",
                Map.of(
                        "versions",
                        Map.of(
                                "lexicon", snapshot.lexiconVersion(),
                                "model", snapshot.model().version(),
                                "policy", policies),
                        "snapshot",
                        Map.of(
                                "state",
                                status.state().name(),
                                "loadedAt",
                                status.loadedAt().toString(),
                                "lastCheckedAt",
                                status.lastCheckedAt().toString(),
                                "lastReloadDurationMillis",
                                status.lastReloadDuration().toMillis())));
    }
}
