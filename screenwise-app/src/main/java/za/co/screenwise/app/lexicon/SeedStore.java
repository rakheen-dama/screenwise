package za.co.screenwise.app.lexicon;

/** Writes seed data. */
interface SeedStore {

    /**
     * Upserts every row by id and records a new lexicon version, all in one transaction, so the
     * version bump (and its NOTIFY) covers exactly these rows.
     *
     * @return the new lexicon version
     */
    long save(SeedData data, String changeSummary);
}
