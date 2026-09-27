package za.co.screenwise.app.archfixture.requestpath;

import za.co.screenwise.app.lexicon.SnapshotSource;

/** A request-path entry point that reads the snapshot's source: breaks the rule on purpose. */
public final class ReloadingController {

    private final SnapshotSource source;

    public ReloadingController(SnapshotSource source) {
        this.source = source;
    }

    public long version() {
        return source.currentVersion().lexicon();
    }
}
