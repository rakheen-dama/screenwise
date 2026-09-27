package za.co.screenwise.app.lexicon;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import za.co.screenwise.core.data.LanguageTag;
import za.co.screenwise.core.taxonomy.Category;
import za.co.screenwise.core.taxonomy.Severity;
import za.co.screenwise.core.taxonomy.TargetGroup;

/**
 * Lexicon changes from the admin console under the two-person rule of docs/standards/security.md:
 * an editor adds a term as a DRAFT, and a different person with the approver role activates or
 * rejects it. Activation records a lexicon version, which every instance's snapshot reloader picks
 * up within seconds; a rejected draft is RETIRED so its id is never reused. The creator check lives
 * in the store, the only place that knows who drafted a row.
 */
@Service
public class LexiconEditor {

    static final int MAX_TERM_CODE_POINTS = 100;

    /** The severities a lexicon entry may have: all but NONE, which only describes a clean signal. */
    public static final List<Severity> SEVERITIES = Arrays.stream(Severity.values())
            .filter(severity -> severity != Severity.NONE)
            .toList();

    /** Why an activation was refused: the approver drafted the entry. Fixed, so it can be proven. */
    public static final String OWN_DRAFT = "A draft must be activated by someone other than the person who added it.";

    /** Why an action was refused: no DRAFT entry has that id (unknown, already decided, or malformed). */
    public static final String NOT_A_DRAFT = "This entry is not a draft.";

    // The curated-id rule of core's LexiconLoader; anything else never reaches the store.
    private static final Pattern ID = Pattern.compile("LEX-" + LanguageTag.SHAPE + "-[0-9]{1,9}");

    private final LexiconEditStore store;

    LexiconEditor(LexiconEditStore store) {
        this.store = store;
    }

    /** A term as the form sent it, unvalidated. */
    public record Form(
            @Nullable String term,
            @Nullable String languages,
            @Nullable String category,
            @Nullable String targetGroup,
            @Nullable String severity) {

        @Override
        public String toString() {
            return "Form[languages=" + languages + ", category=" + category + ", severity=" + severity + "]";
        }
    }

    /** The result of an add: the new draft's id. */
    public record Added(String id) {}

    /** The result of an activation: the entry's id and the lexicon version it went live in. */
    public record Activated(String id, long version) {}

    /**
     * One lexicon row for the console list.
     *
     * @param createdBy the console user who drafted it; null for rows from the seed import
     */
    public record Entry(
            String id,
            String term,
            String category,
            String severity,
            String status,
            @Nullable String createdBy) {

        /** SEVERE terms are blurred on screen until clicked. */
        public boolean severe() {
            return Severity.SEVERE.name().equals(severity);
        }

        @Override
        public String toString() {
            return "Entry[id=" + id + "]";
        }
    }

    /** The form was not valid; the message names the field and the rule, never the value. */
    public static final class InvalidTerm extends RuntimeException {

        private static final long serialVersionUID = 1L;

        InvalidTerm(String message) {
            super(message, null, false, false);
        }
    }

    /** An activation or rejection that could not happen; the message is one of the fixed reasons. */
    public static final class Refused extends RuntimeException {

        private static final long serialVersionUID = 1L;

        public Refused(String message) {
            super(message, null, false, false);
        }
    }

    /**
     * Validates and stores the term as a draft for an approver to decide on.
     *
     * @throws InvalidTerm if a field breaks a rule; nothing is stored
     */
    public Added add(Form form, String editor) {
        return store.add(validate(form), editor);
    }

    /**
     * Makes a draft live, on behalf of someone other than its creator.
     *
     * @throws Refused if the entry is not a draft or the approver drafted it; nothing changes
     */
    public Activated activate(String id, String approver) {
        return store.activate(draftId(id), approver);
    }

    /**
     * Turns a draft down; it stays as RETIRED so the id is not reused.
     *
     * @throws Refused if the entry is not a draft; nothing changes
     */
    public void reject(String id, String approver) {
        store.reject(draftId(id), approver);
    }

    /** Every entry, newest first. */
    public List<Entry> list() {
        return store.list();
    }

    /** Drafts awaiting an approver, oldest first. */
    public List<Entry> drafts() {
        return store.drafts();
    }

    private static String draftId(String id) {
        if (!ID.matcher(id).matches()) {
            throw new Refused(NOT_A_DRAFT);
        }
        return id;
    }

    static NewTerm validate(Form form) {
        String term = form.term() == null ? "" : form.term().strip().toLowerCase(Locale.ROOT);
        if (term.isEmpty()) {
            throw new InvalidTerm("Term is required.");
        }
        if (term.codePointCount(0, term.length()) > MAX_TERM_CODE_POINTS) {
            throw new InvalidTerm("Term must be at most " + MAX_TERM_CODE_POINTS + " characters.");
        }
        if (term.codePoints().anyMatch(Character::isISOControl)) {
            throw new InvalidTerm("Term must not contain control characters.");
        }
        // Zero-width and bidi characters display deceptively in lists and audit rows.
        if (term.codePoints().anyMatch(codePoint -> Character.getType(codePoint) == Character.FORMAT)) {
            throw new InvalidTerm("Term must not contain invisible formatting characters.");
        }
        List<String> languages = languages(form.languages());
        Category category = constant(Category.class, form.category(), "Category");
        Severity severity = constant(Severity.class, form.severity(), "Severity");
        if (!SEVERITIES.contains(severity)) {
            throw new InvalidTerm("Severity must be LOW, MEDIUM, HIGH or SEVERE.");
        }
        Optional<TargetGroup> target =
                form.targetGroup() == null || form.targetGroup().isBlank()
                        ? Optional.empty()
                        : Optional.of(constant(TargetGroup.class, form.targetGroup(), "Target group"));
        if (category.requiresTargetGroup() && target.isEmpty()) {
            throw new InvalidTerm("Target group is required for " + category + ".");
        }
        return new NewTerm(term, languages, category, target, severity);
    }

    private static List<String> languages(@Nullable String value) {
        List<String> languages = new ArrayList<>();
        if (value != null) {
            Arrays.stream(value.split("[,|\\s]+")).filter(tag -> !tag.isEmpty()).forEach(languages::add);
        }
        if (languages.isEmpty()) {
            throw new InvalidTerm("Languages are required.");
        }
        if (languages.stream().anyMatch(tag -> tag.equals(LanguageTag.ALL) || tag.startsWith(LanguageTag.ALL + "-"))) {
            // Universal terms are curated in all.csv, where the validator checks them against every language file.
            throw new InvalidTerm(
                    "Terms blocked in every language are added through data/lexicon/all.csv, not the console.");
        }
        for (String tag : languages) {
            // The id's shape, stricter than the loader's language rule, so any tag can name an id.
            if (!LanguageTag.isPrintable(tag)) {
                throw new InvalidTerm("Languages must be codes such as en, zu, nso or en-ZA.");
            }
        }
        return List.copyOf(languages);
    }

    private static <E extends Enum<E>> E constant(Class<E> type, @Nullable String value, String field) {
        if (value == null || value.isBlank()) {
            throw new InvalidTerm(field + " is required.");
        }
        for (E constant : type.getEnumConstants()) {
            if (constant.name().equals(value)) {
                return constant;
            }
        }
        throw new InvalidTerm(field + " is not a known value.");
    }
}
