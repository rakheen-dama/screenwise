package za.co.screenwise.core.data;

import java.io.IOException;
import java.io.Reader;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;

/**
 * Reads the restricted-names CSV file (data/restricted-names/README.md) into {@link RestrictedName}
 * values. A row that breaks a rule is reported and left out, and checking carries on.
 */
public final class RestrictedNameLoader {

    /** The header the file must have, in this order. */
    public static final List<String> COLUMNS = List.of(
            "id",
            "name",
            "aliases",
            "list_type",
            "match_rule",
            "qualifiers",
            "exceptions",
            "legal_basis",
            "owner",
            "review_date",
            "status");

    static final Pattern ID = Pattern.compile("RN-[0-9]{1,9}");
    private static final Pattern DATE = Pattern.compile("[0-9]{4}-[0-9]{2}-[0-9]{2}");

    private RestrictedNameLoader() {}

    /** Parses a restricted-names file. {@code source} names the file in problems. */
    public static ParseResult<RestrictedName> parse(String source, Reader in) throws IOException {
        return parse(source, in, new IdRegistry());
    }

    /**
     * Loads a restricted-names file for the engine.
     *
     * @return the ACTIVE entries, in file order
     * @throws DataValidationException if the file has any problem
     */
    public static List<RestrictedName> load(String source, Reader in) throws IOException {
        List<RestrictedName> active = new ArrayList<>();
        for (RestrictedName name : parse(source, in).entriesOrThrow()) {
            if (name.status() == EntryStatus.ACTIVE) {
                active.add(name);
            }
        }
        return active;
    }

    static ParseResult<RestrictedName> parse(String source, Reader in, IdRegistry ids) throws IOException {
        Problems problems = new Problems(source);
        List<RestrictedName> entries = new ArrayList<>();
        for (CsvReader.Row row : CsvTable.dataRows(in, COLUMNS, ID, problems)) {
            int before = problems.count();
            RestrictedName entry = entry(new RowFields(COLUMNS, row, ID, problems), ids, source);
            if (entry != null && problems.count() == before) {
                entries.add(entry);
            }
        }
        return new ParseResult<>(entries, problems.all());
    }

    private static @Nullable RestrictedName entry(RowFields f, IdRegistry ids, String source) {
        String id = f.text("id", true);
        if (id != null) {
            if (id.length() > Problems.MAX_ID_LENGTH || !ID.matcher(id).matches()) {
                f.problem("id must look like RN-<number>");
            } else {
                String earlier = ids.register(id, source, f.line());
                if (earlier != null) {
                    f.problem("duplicate id; first defined at " + earlier);
                }
            }
        }
        String name = f.text("name", true);
        List<String> aliases = f.list("aliases", false);
        RestrictedListType listType = f.enumValue("list_type", RestrictedListType.class, true);
        RestrictedMatchRule rule = f.enumValue("match_rule", RestrictedMatchRule.class, true);
        List<String> qualifiers = f.list("qualifiers", false);
        List<String> exceptions = f.list("exceptions", false);
        String legalBasis = f.text("legal_basis", true);
        String owner = f.text("owner", true);
        LocalDate reviewDate = reviewDate(f);
        EntryStatus status = f.enumValue("status", EntryStatus.class, true);

        if (rule != null && qualifiers != null) {
            if (rule.needsQualifiers() && qualifiers.isEmpty()) {
                f.problem("qualifiers are required for " + RestrictedMatchRule.CONTAINS_WITH_QUALIFIER);
            } else if (!rule.needsQualifiers() && !qualifiers.isEmpty()) {
                f.problem("qualifiers are only used by " + RestrictedMatchRule.CONTAINS_WITH_QUALIFIER);
            }
        }
        if (name != null && aliases != null && exceptions != null) {
            checkExceptions(f, name, aliases, exceptions);
        }

        if (id == null
                || name == null
                || aliases == null
                || listType == null
                || rule == null
                || qualifiers == null
                || exceptions == null
                || legalBasis == null
                || owner == null
                || reviewDate == null
                || status == null) {
            return null;
        }
        return new RestrictedName(
                id, name, aliases, listType, rule, qualifiers, exceptions, legalBasis, owner, reviewDate, status);
    }

    private static @Nullable LocalDate reviewDate(RowFields f) {
        String value = f.text("review_date", true);
        if (value == null) {
            return null;
        }
        // LocalDate.parse alone would also accept a signed year such as +2027-01-01.
        if (DATE.matcher(value).matches()) {
            try {
                return LocalDate.parse(value);
            } catch (DateTimeParseException e) {
                // Well shaped but not a real date, such as 30 February; reported below.
            }
        }
        f.problem("review_date must be a date, YYYY-MM-DD");
        return null;
    }

    private static void checkExceptions(RowFields f, String name, List<String> aliases, List<String> exceptions) {
        List<String> spellings = new ArrayList<>();
        spellings.add(name.toLowerCase(Locale.ROOT));
        for (String alias : aliases) {
            spellings.add(alias.toLowerCase(Locale.ROOT));
        }
        for (String exception : exceptions) {
            String folded = exception.toLowerCase(Locale.ROOT);
            if (spellings.stream().noneMatch(folded::contains)) {
                f.problem("every exception must contain the name or an alias");
                return;
            }
        }
    }
}
