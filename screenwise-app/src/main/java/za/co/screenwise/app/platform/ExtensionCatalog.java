package za.co.screenwise.app.platform;

import java.util.Collection;
import java.util.Set;

/** Reads which Postgres extensions are installed in the application's database. */
interface ExtensionCatalog {

    /**
     * Returns the subset of {@code names} that are installed. Never null; empty when none are.
     * Throws an unchecked exception when the database cannot be queried.
     */
    Set<String> installed(Collection<String> names);
}
