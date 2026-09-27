package za.co.screenwise.core.data;

import java.io.IOException;
import java.io.Reader;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;
import za.co.screenwise.core.normalise.DefaultNormaliser;
import za.co.screenwise.core.normalise.NormalisedText;
import za.co.screenwise.core.normalise.Normaliser;
import za.co.screenwise.core.normalise.Words;
import za.co.screenwise.core.taxonomy.Category;
import za.co.screenwise.core.taxonomy.Severity;
import za.co.screenwise.core.taxonomy.TargetGroup;

/**
 * Reads lexicon CSV files (data/lexicon/README.md) into {@link LexiconEntry} values.
 *
 * <p>Every rule in the README is checked. A row that breaks one is reported and left out, and
 * checking carries on, so one run lists everything wrong with a file.
 */
public final class LexiconLoader {

    /** The header every lexicon file must have, in this order. */
    public static final List<String> COLUMNS = List.of(
            "id",
            "term",
            "variants",
            "languages",
            "category",
            "target_group",
            "severity",
            "match_mode",
            "fuzzy_tolerance",
            "allow_phrases",
            "status",
            "provenance",
            "notes");

    /** Shortest spelling, in code points, that may carry fuzzy tolerance 1. Shorter terms collide with innocent words. */
    public static final int MIN_LENGTH_FOR_TOLERANCE_1 = 6;

    /** Shortest spelling, in code points, that may carry fuzzy tolerance 2. */
    public static final int MIN_LENGTH_FOR_TOLERANCE_2 = 10;

    /** The largest fuzzy tolerance an entry may carry. */
    public static final int MAX_FUZZY_TOLERANCE = 2;

    /** The primary form is the same for every {@link DefaultNormaliser}, so one without derived candidates will do. */
    private static final Normaliser PRIMARY = new DefaultNormaliser(1);

    /**
     * Shortest spelling, in code points, that may carry {@code tolerance}: the one rule the loader
     * and the fuzzy matcher share.
     *
     * @throws IllegalArgumentException unless {@code tolerance} is 1 or 2
     */
    public static int minimumFuzzyLength(int tolerance) {
        return switch (tolerance) {
            case 1 -> MIN_LENGTH_FOR_TOLERANCE_1;
            case 2 -> MIN_LENGTH_FOR_TOLERANCE_2;
            default -> throw new IllegalArgumentException("fuzzy tolerance must be 1 or 2");
        };
    }

    // The languages column is never printed, so any tag-shaped value is accepted there.
    private static final Pattern LANGUAGE_TAG = Pattern.compile("[a-z]{2,}(?:-[A-Za-z0-9]+)*");

    // Ids are printed in problems, so their language part has the closed printable shape: no term can hide in one.
    static final Pattern CURATED_ID = Pattern.compile("LEX-" + LanguageTag.SHAPE + "-[0-9]{1,9}");
    static final Pattern CANDIDATE_ID = Pattern.compile("[A-Z]{2,8}-" + LanguageTag.SHAPE + "-[0-9]{1,9}");
    private static final Pattern UNIVERSAL_ID = Pattern.compile("[A-Z]{2,8}-" + LanguageTag.ALL + "-[0-9]{1,9}");
    private static final Pattern REGIONAL_ALL_ID =
            Pattern.compile("[A-Z]{2,8}-" + LanguageTag.ALL + "-[A-Z]{2}-[0-9]{1,9}");

    /** The one curated file that holds universal entries, and holds nothing else. */
    private static final String UNIVERSAL_FILE = "all.csv";

    /** Example files pin every row shape in one file (and are the test stacks' seed), so they may mix. */
    private static final String EXAMPLES = "examples/";

    private LexiconLoader() {}

    /**
     * Parses a curated lexicon file. {@code source} is the file's path relative to the data root
     * ({@code lexicon/en.csv}): it names the file in problems and decides where universal rows may
     * be (only in a file named {@code all.csv}, or in an example file under {@code examples/}).
     */
    public static ParseResult<LexiconEntry> parse(String source, Reader in) throws IOException {
        return parse(source, in, Origin.CURATED, new IdRegistry());
    }

    /**
     * Loads a curated lexicon file for the engine. {@code source} is as for {@link #parse(String, Reader)}.
     *
     * @return the ACTIVE entries, in file order
     * @throws DataValidationException if the file has any problem
     */
    public static List<LexiconEntry> load(String source, Reader in) throws IOException {
        List<LexiconEntry> active = new ArrayList<>();
        for (LexiconEntry entry : parse(source, in).entriesOrThrow()) {
            if (entry.status() == EntryStatus.ACTIVE) {
                active.add(entry);
            }
        }
        return active;
    }

    static ParseResult<LexiconEntry> parse(String source, Reader in, Origin origin, IdRegistry ids) throws IOException {
        Problems problems = new Problems(source);
        List<LexiconEntry> entries = new ArrayList<>();
        Pattern idPattern = origin == Origin.CURATED ? CURATED_ID : CANDIDATE_ID;
        for (CsvReader.Row row : CsvTable.dataRows(in, COLUMNS, idPattern, problems)) {
            int before = problems.count();
            RowFields fields = new RowFields(COLUMNS, row, idPattern, problems);
            LexiconEntry entry = entry(fields, origin, ids, source);
            if (entry != null && problems.count() == before) {
                entries.add(entry);
            }
        }
        return new ParseResult<>(entries, problems.all());
    }

    private static @Nullable LexiconEntry entry(RowFields f, Origin origin, IdRegistry ids, String source) {
        String id = f.text("id", true);
        if (id != null) {
            checkId(f, id, origin, ids, source);
        }
        String term = f.text("term", true);
        List<String> variants = f.list("variants", false);
        List<String> languages = f.list("languages", true);
        Category category = f.enumValue("category", Category.class, true);
        TargetGroup targetGroup = f.enumValue("target_group", TargetGroup.class, false);
        Severity severity = f.enumValue("severity", Severity.class, true);
        MatchMode matchMode = f.enumValue("match_mode", MatchMode.class, true);
        Integer tolerance = tolerance(f);
        List<String> allowPhrases = f.list("allow_phrases", false);
        EntryStatus status = f.enumValue("status", EntryStatus.class, true);
        String provenance = f.text("provenance", true);
        String notes = f.text("notes", false);

        if (term != null && !isLowerCase(term)) {
            f.problem("term must be lower case");
        }
        if (variants != null && !variants.stream().allMatch(LexiconLoader::isLowerCase)) {
            f.problem("variants must be lower case");
        }
        if (languages != null
                && !languages.stream().allMatch(tag -> LANGUAGE_TAG.matcher(tag).matches())) {
            f.problem("languages must be BCP 47 tags or lower-case variety names");
        }
        if (severity == Severity.NONE) {
            f.problem("severity must be LOW, MEDIUM, HIGH or SEVERE");
        }
        if (category != null
                && category.requiresTargetGroup()
                && targetGroup == null
                && origin == Origin.CURATED
                && f.isEmpty("target_group")) {
            f.problem("target_group is required for " + category);
        }
        if (status != null && origin == Origin.CANDIDATE && status != EntryStatus.DRAFT) {
            f.problem("candidate rows must have status DRAFT");
        }
        if (term != null && variants != null && tolerance != null && severity != null) {
            checkFuzzy(f, term, variants, tolerance, severity);
        }
        if (term != null && variants != null && allowPhrases != null) {
            checkAllowPhrases(f, term, variants, allowPhrases);
        }
        if (id != null && languages != null && allowPhrases != null) {
            checkUniversal(f, id, languages, allowPhrases, origin, source);
        }

        if (id == null
                || term == null
                || variants == null
                || languages == null
                || category == null
                || severity == null
                || matchMode == null
                || tolerance == null
                || allowPhrases == null
                || status == null
                || provenance == null
                || notes == null) {
            return null;
        }
        return new LexiconEntry(
                id,
                term,
                variants,
                languages,
                category,
                Optional.ofNullable(targetGroup),
                severity,
                matchMode,
                tolerance,
                allowPhrases,
                status,
                provenance,
                notes);
    }

    private static void checkId(RowFields f, String id, Origin origin, IdRegistry ids, String source) {
        boolean curated = origin == Origin.CURATED;
        if (id.length() > Problems.MAX_ID_LENGTH
                || !(curated ? CURATED_ID : CANDIDATE_ID).matcher(id).matches()) {
            f.problem(curated ? "id must look like LEX-<lang>-<number>" : "id must look like <SOURCE>-<lang>-<number>");
            return;
        }
        String earlier = ids.register(id, source, f.line());
        if (earlier != null) {
            f.problem("duplicate id; first defined at " + earlier);
        }
    }

    private static @Nullable Integer tolerance(RowFields f) {
        String value = f.text("fuzzy_tolerance", true);
        if (value == null) {
            return null;
        }
        return switch (value) {
            case "0" -> 0;
            case "1" -> 1;
            case "2" -> 2;
            default -> {
                f.problem("fuzzy_tolerance must be 0, 1 or 2");
                yield null;
            }
        };
    }

    private static void checkFuzzy(RowFields f, String term, List<String> variants, int tolerance, Severity severity) {
        if (tolerance == 0) {
            return;
        }
        if (!severity.isAtLeast(Severity.HIGH)) {
            f.problem("fuzzy_tolerance above 0 is only for HIGH or SEVERE terms");
            return;
        }
        // Judged on the primary form, which is what the fuzzy matcher compares, so a spelling accepted
        // here is never skipped there.
        List<NormalisedText> forms = new ArrayList<>();
        forms.add(PRIMARY.normalise(term).getFirst());
        for (String variant : variants) {
            forms.add(PRIMARY.normalise(variant).getFirst());
        }
        int minimum = minimumFuzzyLength(tolerance);
        if (!forms.stream().allMatch(form -> form.length() >= minimum)) {
            f.problem("fuzzy_tolerance " + tolerance + " needs every spelling to be at least " + minimum
                    + " code points");
        }
        // Fuzzy matching compares one word of the input at a time, so a spelling of several words would never match.
        if (!forms.stream().allMatch(Words::isSingleWord)) {
            f.problem("fuzzy_tolerance above 0 needs every spelling to be one word");
        }
    }

    private static void checkAllowPhrases(RowFields f, String term, List<String> variants, List<String> phrases) {
        for (String phrase : phrases) {
            String folded = phrase.toLowerCase(Locale.ROOT);
            if (!folded.contains(term) && variants.stream().noneMatch(folded::contains)) {
                f.problem("every allow_phrase must contain the term or a variant");
                return;
            }
        }
    }

    private static void checkUniversal(
            RowFields f, String id, List<String> languages, List<String> allowPhrases, Origin origin, String source) {
        if (REGIONAL_ALL_ID.matcher(id).matches()
                || languages.stream().anyMatch(tag -> tag.startsWith(LanguageTag.ALL + "-"))) {
            f.problem("language " + LanguageTag.ALL + " takes no region, in the id or in languages");
            return;
        }
        if (languages.contains(LanguageTag.ALL) && languages.size() > 1) {
            f.problem("languages " + LanguageTag.ALL + " must stand alone");
            return;
        }
        boolean universal = !languages.isEmpty() && languages.getFirst().equals(LanguageTag.ALL);
        if (universal != UNIVERSAL_ID.matcher(id).matches()) {
            f.problem(
                    universal
                            ? "a universal entry's id must look like LEX-" + LanguageTag.ALL + "-<number>"
                            : "an id with language " + LanguageTag.ALL + " needs languages " + LanguageTag.ALL);
        }
        String path = source.replace('\\', '/');
        boolean universalFile = origin == Origin.CURATED
                && path.substring(path.lastIndexOf('/') + 1).equals(UNIVERSAL_FILE);
        if (universalFile && !universal) {
            f.problem("every row in " + UNIVERSAL_FILE + " must have languages " + LanguageTag.ALL);
        }
        if (universal && !universalFile && !path.startsWith(EXAMPLES)) {
            f.problem("languages " + LanguageTag.ALL + " belongs in " + UNIVERSAL_FILE);
        }
        if (universal && !allowPhrases.isEmpty()) {
            f.problem("a universal entry takes no allow_phrases");
        }
    }

    private static boolean isLowerCase(String text) {
        return text.equals(text.toLowerCase(Locale.ROOT));
    }
}
