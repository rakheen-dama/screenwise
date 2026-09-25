package za.co.screenwise.app.lexicon;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import za.co.screenwise.core.data.LanguageTag;
import za.co.screenwise.core.taxonomy.Category;
import za.co.screenwise.core.taxonomy.Severity;
import za.co.screenwise.core.taxonomy.TargetGroup;

/**
 * Adds a lexicon term from the admin console and makes it live. For the skeleton a term is
 * activated as soon as it is added, without the second approver docs/standards/security.md
 * requires, so this is refused unless {@link LexiconConsoleProperties} switches it on (only the
 * {@code e2e} profile does); the version row records the missing approval. The new version is picked up by every instance's snapshot reloader within seconds.
 */
// SKELETON: completed by T-031 (DRAFT, review and two-person activation as separate steps)
@Service
public class LexiconEditor {

    static final int MAX_TERM_CODE_POINTS = 100;

    /** The severities a lexicon entry may have: all but NONE, which only describes a clean signal. */
    public static final List<Severity> SEVERITIES = Arrays.stream(Severity.values())
            .filter(severity -> severity != Severity.NONE)
            .toList();

    static final String SWITCHED_OFF =
            "Adding and activating in one step is switched off here; two-person approval arrives with T-031.";

    private final LexiconEditStore store;
    private final boolean activateImmediately;

    LexiconEditor(LexiconEditStore store, LexiconConsoleProperties properties) {
        this.store = store;
        this.activateImmediately = properties.activateImmediately();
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

    /** The result of an add: the new entry's id and the lexicon version it went live in. */
    public record Added(String id, long version) {}

    /** One lexicon row for the console list. */
    public record Entry(String id, String term, String category, String severity, String status) {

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

    /**
     * Validates, stores, activates.
     *
     * @throws InvalidTerm if a field breaks a rule, or one-step activation is switched off; nothing
     *     is stored
     */
    public Added addAndActivate(Form form, String editor) {
        NewTerm term = validate(form);
        if (!activateImmediately) {
            throw new InvalidTerm(SWITCHED_OFF);
        }
        return store.addAndActivate(term, editor);
    }

    /** Every entry, newest first. */
    public List<Entry> list() {
        return store.list();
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
