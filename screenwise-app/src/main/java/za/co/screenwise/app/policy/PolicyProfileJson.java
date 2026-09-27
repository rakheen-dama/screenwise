package za.co.screenwise.app.policy;

import java.util.EnumMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;
import tools.jackson.core.JacksonException;
import tools.jackson.core.StreamReadFeature;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import za.co.screenwise.core.policy.PolicyProfile;
import za.co.screenwise.core.policy.SeverityThresholds;
import za.co.screenwise.core.policy.Thresholds;
import za.co.screenwise.core.policy.Uncertainty;
import za.co.screenwise.core.taxonomy.Category;
import za.co.screenwise.core.taxonomy.Severity;

/**
 * The stored form of a policy profile: the {@code rules} column of {@code policy_profile}, whose name
 * and version are columns of their own (docs/design/09-policy-profiles.md).
 *
 * <pre>{@code
 * {"thresholds": {"PROFANITY": {"LOW": {"review": 1.0, "block": 1.0}, "MEDIUM": ..., "HIGH": ..., "SEVERE": ...}, ...},
 *  "uncertainty": {"minimumCoverage": 0.6, "modelConfidence": 0.9},
 *  "verifiedOwners": ["RN-..."]}
 * }</pre>
 *
 * <p>Every field is required and an unknown one is refused, so a misspelt field fails the load instead
 * of silently changing a verdict. The tree is walked by hand rather than bound, so that a failure
 * names the row and the field path and never a stored value: Jackson's own messages quote input.
 */
public final class PolicyProfileJson {

    private static final JsonMapper JSON = JsonMapper.builder()
            .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
            .build();

    private static final Set<String> ROOT = Set.of("thresholds", "uncertainty", "verifiedOwners");
    private static final Set<String> THRESHOLDS = Set.of("review", "block");
    private static final Set<String> UNCERTAINTY = Set.of("minimumCoverage", "modelConfidence");

    private PolicyProfileJson() {}

    /**
     * Reads one stored profile.
     *
     * @param name the row's {@code name}
     * @param version the row's {@code version}
     * @param rules the row's {@code rules}
     * @throws IllegalArgumentException if the rules do not describe a valid profile; the message
     *     names the row and the field, never a value
     */
    public static PolicyProfile parse(String name, long version, String rules) {
        try {
            return read(name, version, rules);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException(
                    "policy_profile " + name + " version " + version + ": " + e.getMessage());
        }
    }

    private static PolicyProfile read(String name, long version, String rules) {
        if (name.isBlank()) {
            throw new IllegalArgumentException("name must not be blank");
        }
        JsonNode root;
        try {
            root = JSON.readTree(rules);
        } catch (JacksonException e) {
            // Not chained: the parser's message quotes the input.
            throw new IllegalArgumentException("rules is not valid JSON");
        }
        exactly(root, "rules", ROOT);
        PolicyProfile.Builder builder = PolicyProfile.builder(name, version);
        thresholds(root.required("thresholds"), builder);
        builder.uncertainty(uncertainty(root.required("uncertainty")));
        builder.verifiedOwners(verifiedOwners(root.required("verifiedOwners")));
        return checked("rules", builder::build);
    }

    private static void thresholds(JsonNode node, PolicyProfile.Builder builder) {
        String path = "rules.thresholds";
        for (Map.Entry<String, JsonNode> category : object(node, path).properties()) {
            String categoryPath = path + "." + category.getKey();
            Category key = constant(Category.class, category.getKey(), categoryPath, "a category");
            Map<Severity, Thresholds> bySeverity = new EnumMap<>(Severity.class);
            for (Map.Entry<String, JsonNode> severity :
                    object(category.getValue(), categoryPath).properties()) {
                String severityPath = categoryPath + "." + severity.getKey();
                Severity level = constant(Severity.class, severity.getKey(), severityPath, "a severity");
                JsonNode pair = exactly(severity.getValue(), severityPath, THRESHOLDS);
                double review = number(pair, "review", severityPath);
                double block = number(pair, "block", severityPath);
                bySeverity.put(level, checked(severityPath, () -> new Thresholds(review, block)));
            }
            builder.rule(key, checked(categoryPath, () -> new SeverityThresholds(bySeverity)));
        }
    }

    private static Uncertainty uncertainty(JsonNode node) {
        String path = "rules.uncertainty";
        exactly(node, path, UNCERTAINTY);
        double minimumCoverage = number(node, "minimumCoverage", path);
        double modelConfidence = number(node, "modelConfidence", path);
        return checked(path, () -> new Uncertainty(minimumCoverage, modelConfidence));
    }

    private static Set<String> verifiedOwners(JsonNode node) {
        String path = "rules.verifiedOwners";
        if (!node.isArray()) {
            throw new IllegalArgumentException(path + " must be an array of strings");
        }
        Set<String> ids = new LinkedHashSet<>();
        for (JsonNode id : node.values()) {
            if (!id.isString()) {
                throw new IllegalArgumentException(path + " must be an array of strings");
            }
            ids.add(id.stringValue());
        }
        return ids;
    }

    private static JsonNode object(JsonNode node, String path) {
        if (!node.isObject()) {
            throw new IllegalArgumentException(path + " must be an object");
        }
        return node;
    }

    /** Checks that {@code node} is an object with every field in {@code required} and no other. */
    private static JsonNode exactly(JsonNode node, String path, Set<String> required) {
        object(node, path);
        for (String field : node.propertyNames()) {
            if (!required.contains(field)) {
                throw new IllegalArgumentException(path + "." + field + " is not a known field");
            }
        }
        for (String field : required) {
            if (!node.has(field)) {
                throw new IllegalArgumentException(path + "." + field + " is missing");
            }
        }
        return node;
    }

    private static double number(JsonNode object, String field, String path) {
        JsonNode node = object.required(field);
        if (!node.isNumber()) {
            throw new IllegalArgumentException(path + "." + field + " must be a number");
        }
        return node.doubleValue();
    }

    /** The constant a key names; the key is a field name, so the message may name it. */
    private static <E extends Enum<E>> E constant(Class<E> type, String key, String path, String what) {
        try {
            return Enum.valueOf(type, key);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException(path + " is not " + what);
        }
    }

    /** Builds a core value, prefixing its own validation message with the path it came from. */
    private static <T> T checked(String path, Supplier<T> build) {
        try {
            return build.get();
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException(path + ": " + e.getMessage());
        }
    }
}
