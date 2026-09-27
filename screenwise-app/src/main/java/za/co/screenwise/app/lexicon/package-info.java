/**
 * Curated data in Postgres: the lexicon, restricted names, benign vocabulary and ACTIVE policy
 * profiles the engine snapshot is built from, their versions, and the importer (a command and the
 * {@code e2e} start-up seed). Public API: {@link za.co.screenwise.app.lexicon.SnapshotSource}, {@link
 * za.co.screenwise.app.lexicon.SnapshotData}, {@link za.co.screenwise.app.lexicon.SnapshotVersion},
 * {@link za.co.screenwise.app.lexicon.SeedImport} and
 * {@link za.co.screenwise.app.lexicon.DataImportCommand}.
 */
@NullMarked
package za.co.screenwise.app.lexicon;

import org.jspecify.annotations.NullMarked;
