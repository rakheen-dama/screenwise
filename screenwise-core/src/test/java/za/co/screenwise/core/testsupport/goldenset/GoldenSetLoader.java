package za.co.screenwise.core.testsupport.goldenset;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.Reader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;
import tools.jackson.core.JacksonException;
import tools.jackson.core.StreamReadFeature;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import za.co.screenwise.core.data.DataProblem;
import za.co.screenwise.core.data.DataValidationException;
import za.co.screenwise.core.data.LanguageTag;
import za.co.screenwise.core.data.ParseResult;
import za.co.screenwise.core.engine.TextType;
import za.co.screenwise.core.engine.Verdict;
import za.co.screenwise.core.taxonomy.Category;
import za.co.screenwise.core.taxonomy.Severity;
import za.co.screenwise.core.taxonomy.TargetGroup;

/**
 * Reads golden-set JSONL files (data/golden-set/README.md). One instance remembers ids across the
 * files it reads, so a duplicate is reported wherever it is.
 *
 * <p>Problems name file, line, id and rule. No value and no unknown field name is ever repeated,
 * and Jackson's own messages, which quote the source, are replaced.
 */
public final class GoldenSetLoader {

    // Ids are printed, so the shape leaves no room for free text.
    private static final Pattern ID = Pattern.compile("GS-(?:[A-Z]{2,4}-)?[0-9]{1,9}");
    private static final Pattern PROFILE = Pattern.compile("[a-z0-9-]{1,32}");
    private static final Set<String> FIELDS = Set.of(
            "id",
            "text",
            "textType",
            "profile",
            "expectedVerdict",
            "expectedCategories",
            "languages",
            "localeHint",
            "tags",
            "note");

    private static final Set<String> CATEGORY_FIELDS = Set.of("category", "target", "minSeverity");

    private static final JsonMapper JSON = JsonMapper.builder()
            .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
            .build();

    /** Longer lines are refused before Jackson sees them; a real item is a few hundred characters. */
    public static final int MAX_LINE_LENGTH = 4096;

    private final Map<String, String> firstSeen = new HashMap<>();

    /**
     * Every item of every {@code *.jsonl} file directly in {@code directory}, files in name order, ids
     * unique across them. Problems name each file by its name alone.
     *
     * @throws DataValidationException with the problems of every file, if any file has one
     */
    public static List<GoldenItem> loadAll(Path directory) {
        GoldenSetLoader loader = new GoldenSetLoader();
        List<GoldenItem> items = new ArrayList<>();
        List<DataProblem> problems = new ArrayList<>();
        try (Stream<Path> files = Files.list(directory)) {
            for (Path file : files.filter(path -> path.getFileName().toString().endsWith(".jsonl"))
                    .sorted()
                    .toList()) {
                try (Reader in = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
                    ParseResult<GoldenItem> parsed =
                            loader.parse(file.getFileName().toString(), in);
                    items.addAll(parsed.entries());
                    problems.addAll(parsed.problems());
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        if (!problems.isEmpty()) {
            throw new DataValidationException(problems);
        }
        return items;
    }

    /** Parses one file. {@code source} names it in problems. */
    public ParseResult<GoldenItem> parse(String source, Reader in) {
        List<GoldenItem> items = new ArrayList<>();
        List<DataProblem> problems = new ArrayList<>();
        BufferedReader lines = new BufferedReader(in);
        int number = 0;
        try {
            for (String line = lines.readLine(); line != null; line = lines.readLine()) {
                number++;
                if (number == 1 && line.startsWith("\uFEFF")) {
                    line = line.substring(1);
                }
                if (!line.isBlank()) {
                    Item item = new Item(source, number, problems);
                    GoldenItem parsed = item.read(line);
                    if (parsed != null && !item.failed) {
                        items.add(parsed);
                    }
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return new ParseResult<>(items, problems);
    }

    private record CategoryAndTarget(Category category, Optional<TargetGroup> target) {}

    /** One line being read; collects its problems under its id once the id is known to be safe. */
    private final class Item {

        private final String source;
        private final int line;
        private final List<DataProblem> problems;
        private Optional<String> id = Optional.empty();
        private boolean failed;

        Item(String source, int line, List<DataProblem> problems) {
            this.source = source;
            this.line = line;
            this.problems = problems;
        }

        void problem(String message) {
            failed = true;
            problems.add(new DataProblem(source, line, id, message));
        }

        @Nullable
        GoldenItem read(String text) {
            if (text.length() > MAX_LINE_LENGTH) {
                problem("line is longer than " + MAX_LINE_LENGTH + " characters");
                return null;
            }
            JsonNode node;
            try {
                node = JSON.readTree(text);
            } catch (JacksonException e) {
                // The exception's message quotes the line; it must not reach the problem.
                problem("line is not one JSON object");
                return null;
            }
            if (node == null || !node.isObject()) {
                problem("line is not one JSON object");
                return null;
            }
            readId(node);
            if (!FIELDS.containsAll(node.propertyNames())) {
                problem("item has an unknown field");
            }
            String itemText = string(node, "text", true);
            TextType textType = enumValue(node, "textType", TextType.class);
            String profile = string(node, "profile", true);
            if (profile != null && !PROFILE.matcher(profile).matches()) {
                problem("profile must be 1 to 32 lower-case letters, digits or hyphens");
                profile = null;
            }
            Verdict verdict = enumValue(node, "expectedVerdict", Verdict.class);
            List<ExpectedCategory> categories = categories(node);
            List<String> languages = languages(node);
            Optional<String> localeHint = localeHint(node);
            Set<GoldenTag> tags = tags(node);
            if (itemText != null && textType != null) {
                // The API's length limit per text type (docs/design/03-api.md, section 4). Exhaustive, so a new type
                // cannot compile without a limit.
                int limit = switch (textType) {
                    case GROUP_NAME -> 100;
                };
                if (itemText.codePointCount(0, itemText.length()) > limit) {
                    problem("text is longer than " + limit + " code points, the " + textType + " limit");
                }
            }
            String note = string(node, "note", false);

            if (id.isEmpty()
                    || itemText == null
                    || textType == null
                    || profile == null
                    || verdict == null
                    || categories == null
                    || languages == null
                    || tags == null) {
                return null;
            }
            return new GoldenItem(
                    id.get(),
                    itemText,
                    textType,
                    profile,
                    verdict,
                    categories,
                    languages,
                    localeHint,
                    tags,
                    note == null ? "" : note);
        }

        private void readId(JsonNode node) {
            String value = string(node, "id", true);
            if (value == null) {
                return;
            }
            if (value.length() > 32 || !ID.matcher(value).matches()) {
                problem("id must look like GS-[<SET>-]<number>");
                return;
            }
            id = Optional.of(value);
            String earlier = firstSeen.putIfAbsent(value, source + ":" + line);
            if (earlier != null) {
                problem("duplicate id; first defined at " + earlier);
            }
        }

        private @Nullable String string(JsonNode node, String field, boolean required) {
            JsonNode value = node.get(field);
            if (value == null || value.isNull()) {
                if (required) {
                    problem(field + " is required");
                }
                return null;
            }
            if (!value.isString()) {
                problem(field + " must be a string");
                return null;
            }
            return value.stringValue();
        }

        private <E extends Enum<E>> @Nullable E enumValue(JsonNode node, String field, Class<E> type) {
            String value = string(node, field, true);
            return value == null ? null : constant(value, field, type);
        }

        private <E extends Enum<E>> @Nullable E constant(String value, String field, Class<E> type) {
            try {
                return Enum.valueOf(type, value);
            } catch (IllegalArgumentException e) {
                problem(field + " has an unknown value");
                return null;
            }
        }

        private @Nullable JsonNode array(JsonNode node, String field) {
            JsonNode value = node.get(field);
            if (value == null || value.isNull()) {
                problem(field + " is required");
                return null;
            }
            if (!value.isArray()) {
                problem(field + " must be an array");
                return null;
            }
            return value;
        }

        private @Nullable List<ExpectedCategory> categories(JsonNode node) {
            JsonNode array = array(node, "expectedCategories");
            if (array == null) {
                return null;
            }
            List<ExpectedCategory> categories = new ArrayList<>();
            Set<CategoryAndTarget> seen = new HashSet<>();
            boolean ok = true;
            int index = 0;
            for (JsonNode entry : array) {
                ExpectedCategory expected = category(entry, "expectedCategories[" + index + "]");
                index++;
                if (expected == null) {
                    ok = false;
                } else if (!seen.add(new CategoryAndTarget(expected.category(), expected.target()))) {
                    problem("expectedCategories lists " + expected.category() + " with the same target twice");
                    ok = false;
                } else {
                    categories.add(expected);
                }
            }
            return ok ? categories : null;
        }

        private @Nullable ExpectedCategory category(JsonNode entry, String path) {
            if (!entry.isObject()) {
                problem(path + " must be an object");
                return null;
            }
            if (!CATEGORY_FIELDS.containsAll(entry.propertyNames())) {
                problem(path + " has an unknown field");
                return null;
            }
            int before = problems.size();
            Category category = enumValue(entry, "category", Category.class, path);
            Optional<TargetGroup> target = optionalEnum(entry, "target", TargetGroup.class, path);
            Optional<Severity> minSeverity = optionalEnum(entry, "minSeverity", Severity.class, path);
            if (category == null || problems.size() > before) {
                return null;
            }
            if (minSeverity.orElse(Severity.LOW) == Severity.NONE) {
                problem(path + ".minSeverity must be LOW, MEDIUM, HIGH or SEVERE");
                return null;
            }
            if (category.requiresTargetGroup() && target.isEmpty()) {
                problem(path + ".target is required for " + category);
                return null;
            }
            return new ExpectedCategory(category, target, minSeverity);
        }

        private <E extends Enum<E>> @Nullable E enumValue(JsonNode entry, String field, Class<E> type, String path) {
            JsonNode value = entry.get(field);
            if (value == null || value.isNull()) {
                problem(path + "." + field + " is required");
                return null;
            }
            if (!value.isString()) {
                problem(path + "." + field + " must be a string");
                return null;
            }
            return constant(value.stringValue(), path + "." + field, type);
        }

        /** Empty when absent, and also when invalid, in which case a problem has been recorded. */
        private <E extends Enum<E>> Optional<E> optionalEnum(JsonNode entry, String field, Class<E> type, String path) {
            JsonNode value = entry.get(field);
            if (value == null || value.isNull()) {
                return Optional.empty();
            }
            return Optional.ofNullable(enumValue(entry, field, type, path));
        }

        private @Nullable List<String> languages(JsonNode node) {
            JsonNode array = array(node, "languages");
            if (array == null) {
                return null;
            }
            Set<String> languages = new LinkedHashSet<>();
            for (JsonNode entry : array) {
                if (!entry.isString()
                        || !LanguageTag.isPrintable(entry.stringValue())
                        || !languages.add(entry.stringValue())) {
                    languages.clear();
                    break;
                }
            }
            if (languages.isEmpty()) {
                problem("languages must be one or more distinct printable language tags");
                return null;
            }
            return List.copyOf(languages);
        }

        private Optional<String> localeHint(JsonNode node) {
            String value = string(node, "localeHint", false);
            if (value == null) {
                return Optional.empty();
            }
            // Only a real BCP 47 tag survives Locale.forLanguageTag; a named variety such as tsotsitaal would silently
            // become the empty locale on its way to the engine.
            if (!LanguageTag.isPrintable(value)
                    || !Locale.forLanguageTag(value).toLanguageTag().equals(value)) {
                problem("localeHint must be a BCP 47 tag, such as zu or en-ZA");
                return Optional.empty();
            }
            return Optional.of(value);
        }

        private @Nullable Set<GoldenTag> tags(JsonNode node) {
            JsonNode array = array(node, "tags");
            if (array == null) {
                return null;
            }
            Set<GoldenTag> tags = new HashSet<>();
            for (JsonNode entry : array) {
                Optional<GoldenTag> tag = entry.isString() ? GoldenTag.parse(entry.stringValue()) : Optional.empty();
                if (tag.isEmpty() || !tags.add(tag.get())) {
                    problem("tags must be distinct values from the README list");
                    return null;
                }
            }
            return tags;
        }
    }
}
