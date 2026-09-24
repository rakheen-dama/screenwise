package za.co.screenwise.core.data;

import java.time.LocalDate;
import java.util.List;
import java.util.Objects;

/**
 * One row of the restricted-names file: a name only its legitimate owner may use, and why. The
 * format is documented in data/restricted-names/README.md; {@link RestrictedNameLoader} enforces
 * its rules, this record only copies its lists and rejects nulls.
 *
 * <p>{@link #toString()} shows the id only.
 *
 * @param id stable id, {@code RN-<number>}
 * @param name the name as commonly written
 * @param aliases abbreviations and former names
 * @param listType why the name is restricted
 * @param matchRule how it matches
 * @param qualifiers words that must also appear; present exactly when the rule needs them
 * @param exceptions innocent phrases containing the name or an alias
 * @param legalBasis statute, trademark number or contract
 * @param owner who answers for this entry
 * @param reviewDate when the entry must be re-confirmed
 * @param status only {@link EntryStatus#ACTIVE} entries are screened
 */
public record RestrictedName(
        String id,
        String name,
        List<String> aliases,
        RestrictedListType listType,
        RestrictedMatchRule matchRule,
        List<String> qualifiers,
        List<String> exceptions,
        String legalBasis,
        String owner,
        LocalDate reviewDate,
        EntryStatus status) {

    public RestrictedName {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(name, "name");
        aliases = List.copyOf(aliases);
        Objects.requireNonNull(listType, "listType");
        Objects.requireNonNull(matchRule, "matchRule");
        qualifiers = List.copyOf(qualifiers);
        exceptions = List.copyOf(exceptions);
        Objects.requireNonNull(legalBasis, "legalBasis");
        Objects.requireNonNull(owner, "owner");
        Objects.requireNonNull(reviewDate, "reviewDate");
        Objects.requireNonNull(status, "status");
    }

    @Override
    public String toString() {
        return "RestrictedName[id=" + id + "]";
    }
}
