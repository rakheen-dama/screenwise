package za.co.screenwise.core.testsupport.goldenset;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.Set;
import java.util.stream.Collectors;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;
import za.co.screenwise.core.engine.Verdict;
import za.co.screenwise.core.engine.Versions;

/**
 * Writes {@code golden-set-report.md} (for people) and {@code golden-set-report.json} (for tools)
 * from a run. Items appear by id with verdicts and category names; item text and notes never do.
 */
public final class GoldenSetReport {

    public static final String MARKDOWN = "golden-set-report.md";
    public static final String JSON_FILE = "golden-set-report.json";

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private GoldenSetReport() {}

    /** Writes both reports into {@code directory}, creating it if needed. */
    public static void write(GoldenSetRun run, Optional<Baseline> baseline, Path directory) throws IOException {
        Optional<List<String>> failures = baseline.map(run::baselineFailures);
        Files.createDirectories(directory);
        Files.writeString(directory.resolve(MARKDOWN), markdown(run, failures), StandardCharsets.UTF_8);
        Files.writeString(
                directory.resolve(JSON_FILE),
                JSON.writerWithDefaultPrettyPrinter().writeValueAsString(json(run, failures)),
                StandardCharsets.UTF_8);
    }

    private static String markdown(GoldenSetRun run, Optional<List<String>> failures) {
        StringBuilder md = new StringBuilder("# Golden-set report\n\n");
        md.append("Items: ").append(run.outcomes().size()).append(". Mismatches: ");
        md.append(run.mismatches().size()).append(".\n\n");
        md.append("Versions: ")
                .append(run.versions().stream().map(GoldenSetReport::describe).collect(Collectors.joining("; ")))
                .append("\n");
        if (run.versions().size() > 1) {
            md.append("\nWARNING: ")
                    .append(run.versions().size())
                    .append(" version sets answered; the snapshot changed during the run.\n");
        }

        md.append("\n## Baseline\n\n");
        if (failures.isEmpty()) {
            md.append("No baseline was checked.\n");
        } else if (failures.get().isEmpty()) {
            md.append("Every limit is met.\n");
        } else {
            failures.get().forEach(failure -> md.append("- ").append(failure).append('\n'));
        }

        md.append("\n## Metrics\n\n");
        md.append("| Category | Language | Items | TP | FP | FN | Precision | Recall | F1 | Resolution | False allow |"
                + " False block |\n");
        md.append("| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |\n");
        for (Cell cell : run.cells().values()) {
            md.append("| ")
                    .append(cell.key().subject())
                    .append(" | ")
                    .append(cell.key().language());
            md.append(" | ").append(cell.items());
            md.append(" | ").append(cell.truePositives());
            md.append(" | ").append(cell.falsePositives());
            md.append(" | ").append(cell.falseNegatives());
            for (Metric metric : Metric.values()) {
                md.append(" | ").append(format(cell.value(metric)));
            }
            md.append(" |\n");
        }

        md.append("\n## Verdicts, expected (rows) by observed (columns)\n");
        for (String language : run.confusionLanguages()) {
            md.append("\n").append(language).append("\n\n| | ALLOW | BLOCK | REVIEW |\n| --- | --- | --- | --- |\n");
            Map<Verdict, Map<Verdict, Integer>> matrix = run.confusion(language);
            for (Verdict expected : Verdict.values()) {
                md.append("| ").append(expected);
                for (Verdict observed : Verdict.values()) {
                    md.append(" | ")
                            .append(matrix.getOrDefault(expected, Map.of()).getOrDefault(observed, 0));
                }
                md.append(" |\n");
            }
        }

        md.append("\n## Mismatches\n\n");
        if (run.mismatches().isEmpty()) {
            md.append("None.\n");
        } else {
            md.append("| Item | Expected | Observed | Missed | Unexpected |\n| --- | --- | --- | --- | --- |\n");
            for (ItemOutcome outcome : run.mismatches()) {
                md.append("| ").append(outcome.item().id());
                md.append(" | ").append(outcome.item().expectedVerdict());
                md.append(" | ").append(outcome.observed().verdict());
                md.append(" | ").append(names(outcome.missed()));
                md.append(" | ").append(names(outcome.unexpected()));
                md.append(" |\n");
            }
        }
        return md.toString();
    }

    private static ObjectNode json(GoldenSetRun run, Optional<List<String>> failures) {
        ObjectNode root = JSON.createObjectNode();
        root.put("items", run.outcomes().size());
        ArrayNode versions = root.putArray("versions");
        for (Versions v : run.versions()) {
            versions.addObject()
                    .put("lexicon", v.lexicon())
                    .put("model", v.model())
                    .put("policy", v.policy());
        }
        ArrayNode cells = root.putArray("cells");
        for (Cell cell : run.cells().values()) {
            ObjectNode node = cells.addObject()
                    .put("category", cell.key().subject())
                    .put("language", cell.key().language())
                    .put("items", cell.items())
                    .put("truePositives", cell.truePositives())
                    .put("falsePositives", cell.falsePositives())
                    .put("falseNegatives", cell.falseNegatives());
            for (Metric metric : Metric.values()) {
                OptionalDouble value = cell.value(metric);
                if (value.isPresent()) {
                    node.put(metric.jsonName(), value.getAsDouble());
                } else {
                    node.putNull(metric.jsonName());
                }
            }
        }
        ObjectNode confusion = root.putObject("confusion");
        for (String language : run.confusionLanguages()) {
            ObjectNode matrix = confusion.putObject(language);
            run.confusion(language).forEach((expected, row) -> {
                ObjectNode counts = matrix.putObject(expected.name());
                row.forEach((observed, count) -> counts.put(observed.name(), count));
            });
        }
        ArrayNode mismatches = root.putArray("mismatches");
        for (ItemOutcome outcome : run.mismatches()) {
            ObjectNode node = mismatches
                    .addObject()
                    .put("id", outcome.item().id())
                    .put("expected", outcome.item().expectedVerdict().name())
                    .put("observed", outcome.observed().verdict().name());
            outcome.missed().forEach(category -> node.withArray("missed").add(category.name()));
            outcome.unexpected()
                    .forEach(category -> node.withArray("unexpected").add(category.name()));
        }
        if (failures.isPresent()) {
            ArrayNode list = root.putArray("baselineFailures");
            failures.get().forEach(list::add);
        } else {
            root.putNull("baselineFailures");
        }
        return root;
    }

    private static String describe(Versions versions) {
        return "lexicon " + versions.lexicon() + ", model " + versions.model() + ", policy " + versions.policy();
    }

    private static String names(Set<?> categories) {
        return categories.isEmpty()
                ? ""
                : categories.stream().map(Object::toString).collect(Collectors.joining(", "));
    }

    private static String format(OptionalDouble value) {
        return value.isPresent() ? BaselineLimit.format(value.getAsDouble()) : "n/a";
    }
}
