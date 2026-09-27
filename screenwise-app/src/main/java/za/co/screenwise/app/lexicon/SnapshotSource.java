package za.co.screenwise.app.lexicon;

/** Reads the curated data the engine snapshot is built from. Implementations are thread-safe. */
public interface SnapshotSource {

    /**
     * The current lexicon version and ACTIVE policy profile versions; a cheap check for whether a
     * reload is due, equal to {@link SnapshotData#version()} of a load made now.
     */
    SnapshotVersion currentVersion();

    /**
     * Reads the version and every row at one point in time, so the rows are exactly that version's.
     *
     * @throws SnapshotLoadException if a stored row cannot be mapped
     */
    SnapshotData load();
}
