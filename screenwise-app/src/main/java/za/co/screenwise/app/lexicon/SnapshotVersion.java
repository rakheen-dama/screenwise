package za.co.screenwise.app.lexicon;

import java.util.Map;
import java.util.TreeMap;

/**
 * What a snapshot is built at: the lexicon version and the version of every ACTIVE policy profile.
 * Two snapshots built at equal versions serve the same data, so a reload is due exactly when the
 * source's version differs from the served one: a new lexicon version, a new profile version, or a
 * profile activated or retired.
 *
 * @param lexicon the lexicon version, from 1
 * @param policies each ACTIVE profile's version by name; copied
 */
public record SnapshotVersion(long lexicon, Map<String, Long> policies) {

    public SnapshotVersion {
        policies = Map.copyOf(policies);
    }

    @Override
    public String toString() {
        return "lexicon " + lexicon + ", policies " + new TreeMap<>(policies);
    }
}
