package za.co.screenwise.core.match;

import za.co.screenwise.core.data.RestrictedName;
import za.co.screenwise.core.engine.EvidenceRef;
import za.co.screenwise.core.engine.Signal;
import za.co.screenwise.core.engine.SignalSource;
import za.co.screenwise.core.taxonomy.Category;
import za.co.screenwise.core.taxonomy.Severity;

/**
 * One restricted-name hit. {@link #toString()} shows the entry id and span only.
 *
 * @param entry the entry that matched
 * @param start first original code point of the name or alias
 * @param end original code point just past it
 */
public record RestrictedNameMatch(RestrictedName entry, int start, int end) {

    /**
     * The hit as evidence, with its span: always SEVERE with score 1.0, because the list is
     * deterministic and legal.
     */
    public Signal toSignal() {
        return new Signal(
                SignalSource.RESTRICTED_NAME,
                Category.RESTRICTED_NAME,
                Severity.SEVERE,
                1.0,
                new EvidenceRef(entry.id(), start, end));
    }
}
