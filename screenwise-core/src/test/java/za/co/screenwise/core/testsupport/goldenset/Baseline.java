package za.co.screenwise.core.testsupport.goldenset;

import java.io.IOException;
import java.io.Reader;
import java.io.StringWriter;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.Set;
import org.jspecify.annotations.Nullable;
import tools.jackson.core.JacksonException;
import tools.jackson.core.StreamReadFeature;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import za.co.screenwise.core.data.DataProblem;
import za.co.screenwise.core.data.DataValidationException;

/**
 * The committed minimums and maximums the golden set must meet (data/golden-set/baseline.json).
 * Raising a minimum or lowering a maximum is welcome; loosening one needs a human-approved PR.
 *
 * @param limits every limit, in file order
 */
public record Baseline(List<BaselineLimit> limits) {

    /** The only format version so far. Metric definitions are behaviour, so the file says which it was written for. */
    public static final int VERSION = 1;

    private static final Set<String> FIELDS = Set.of("version", "limits");
    private static final Set<String> LIMIT_FIELDS = Set.of("category", "language", "metric", "minimum", "maximum");
    private static final JsonMapper JSON = JsonMapper.builder()
            .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
            .build();

    private record RowAndMetric(CellKey key, Metric metric) {}

    public Baseline {
        limits = List.copyOf(limits);
    }

    /**
     * Reads and validates a baseline file.
     *
     * @throws DataValidationException listing every problem by file, limit index and rule; values are never repeated
     */
    public static Baseline parse(String source, Reader in) {
        String text;
        try {
            StringWriter out = new StringWriter();
            in.transferTo(out);
            text = out.toString();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        List<DataProblem> problems = new ArrayList<>();
        JsonNode root;
        try {
            root = JSON.readTree(text);
        } catch (JacksonException e) {
            // The exception's message quotes the file; it must not reach the problem.
            throw new DataValidationException(List.of(problem(source, "file is not one JSON object")));
        }
        if (root == null || !root.isObject()) {
            throw new DataValidationException(List.of(problem(source, "file is not one JSON object")));
        }
        if (!FIELDS.containsAll(root.propertyNames())) {
            problems.add(problem(source, "baseline has an unknown field"));
        }
        JsonNode version = root.get("version");
        if (version == null || !version.isInt() || version.intValue() != VERSION) {
            problems.add(problem(source, "version must be " + VERSION));
        }
        JsonNode array = root.get("limits");
        List<BaselineLimit> limits = new ArrayList<>();
        if (array == null || !array.isArray()) {
            problems.add(problem(source, "limits must be an array"));
        } else {
            Set<RowAndMetric> seen = new HashSet<>();
            int index = 0;
            for (JsonNode entry : array) {
                String path = "limits[" + index + "]";
                index++;
                limit(entry, path, source, problems).ifPresent(limit -> {
                    if (seen.add(new RowAndMetric(limit.key(), limit.metric()))) {
                        limits.add(limit);
                    } else {
                        problems.add(problem(source, path + " repeats an earlier category, language and metric"));
                    }
                });
            }
        }
        if (!problems.isEmpty()) {
            throw new DataValidationException(problems);
        }
        return new Baseline(limits);
    }

    private static Optional<BaselineLimit> limit(
            JsonNode entry, String path, String source, List<DataProblem> problems) {
        if (!entry.isObject()) {
            problems.add(problem(source, path + " must be an object"));
            return Optional.empty();
        }
        int before = problems.size();
        if (!LIMIT_FIELDS.containsAll(entry.propertyNames())) {
            problems.add(problem(source, path + " has an unknown field"));
        }
        String category = text(entry, "category");
        if (category == null || !CellKey.isSubject(category)) {
            problems.add(problem(source, path + ".category must be ALL or a category name"));
        }
        String language = text(entry, "language");
        if (language == null || !CellKey.isLanguage(language)) {
            problems.add(problem(source, path + ".language must be ALL or a printable language tag"));
        }
        String metricName = text(entry, "metric");
        Optional<Metric> metric = metricName == null ? Optional.empty() : Metric.fromJsonName(metricName);
        if (metric.isEmpty()) {
            problems.add(problem(source, path + ".metric has an unknown value"));
        }
        OptionalDouble minimum = number(entry, "minimum", path, source, problems);
        OptionalDouble maximum = number(entry, "maximum", path, source, problems);
        if (minimum.isPresent() == maximum.isPresent()) {
            problems.add(problem(source, path + " must have exactly one of minimum and maximum"));
        }
        if (metric.isPresent() && metric.get().isVerdictLevel() && category != null && !category.equals(CellKey.ALL)) {
            problems.add(problem(source, path + "." + metric.get().jsonName() + " is only defined for category ALL"));
        }
        if (problems.size() > before || category == null || language == null || metric.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(new BaselineLimit(new CellKey(category, language), metric.get(), minimum, maximum));
    }

    private static @Nullable String text(JsonNode entry, String field) {
        JsonNode value = entry.get(field);
        return value != null && value.isString() ? value.stringValue() : null;
    }

    private static OptionalDouble number(
            JsonNode entry, String field, String path, String source, List<DataProblem> problems) {
        JsonNode value = entry.get(field);
        if (value == null || value.isNull()) {
            return OptionalDouble.empty();
        }
        if (!value.isNumber() || value.doubleValue() < 0 || value.doubleValue() > 1) {
            problems.add(problem(source, path + "." + field + " must be a number from 0 to 1"));
            return OptionalDouble.empty();
        }
        return OptionalDouble.of(value.doubleValue());
    }

    private static DataProblem problem(String source, String message) {
        return new DataProblem(source, 0, Optional.empty(), message);
    }
}
