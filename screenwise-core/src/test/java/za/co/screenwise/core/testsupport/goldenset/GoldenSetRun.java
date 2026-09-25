package za.co.screenwise.core.testsupport.goldenset;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;
import za.co.screenwise.core.engine.Verdict;
import za.co.screenwise.core.engine.Versions;
import za.co.screenwise.core.taxonomy.Category;

/**
 * The result of one golden-set run: every item's outcome and the metrics built from them. Immutable.
 *
 * <p>Two gates: {@link #assertNoMismatches()} for sets where every item must be exactly right (the
 * synthetic examples), and {@link #assertMeetsBaseline(Baseline)} for the curated set.
 */
public final class GoldenSetRun {

    private final List<ItemOutcome> outcomes;
    private final Map<CellKey, Cell> cells;
    private final Map<String, Map<Verdict, Map<Verdict, Integer>>> confusion;
    private final Set<Versions> versions;

    GoldenSetRun(List<ItemOutcome> outcomes) {
        this.outcomes = List.copyOf(outcomes);
        Map<CellKey, Counter> counters = new TreeMap<>();
        Map<String, Map<Verdict, Map<Verdict, Integer>>> matrix = new TreeMap<>();
        Set<Versions> seen = new LinkedHashSet<>();
        for (ItemOutcome outcome : this.outcomes) {
            outcome.observed().versions().ifPresent(seen::add);
            for (String language : languagesOf(outcome)) {
                count(outcome, language, counters);
                matrix.computeIfAbsent(language, l -> emptyMatrix())
                        // emptyMatrix() fills every row, so this never computes; it keeps NullAway satisfied.
                        .computeIfAbsent(outcome.item().expectedVerdict(), v -> new EnumMap<>(Verdict.class))
                        .merge(outcome.observed().verdict(), 1, Integer::sum);
            }
        }
        Map<CellKey, Cell> built = new TreeMap<>();
        counters.forEach((key, counter) -> built.put(key, counter.cell(key)));
        this.cells = Collections.unmodifiableMap(built);
        this.confusion = Collections.unmodifiableMap(matrix);
        this.versions = Collections.unmodifiableSet(seen);
    }

    public List<ItemOutcome> outcomes() {
        return outcomes;
    }

    /** Every row with at least one item, in report order. */
    public Map<CellKey, Cell> cells() {
        return cells;
    }

    public Optional<Cell> cell(CellKey key) {
        return Optional.ofNullable(cells.get(key));
    }

    /** The metric for a row, or empty when the row has no items or the metric is undefined there. */
    public OptionalDouble value(CellKey key, Metric metric) {
        Cell cell = cells.get(key);
        return cell == null ? OptionalDouble.empty() : cell.value(metric);
    }

    /** Expected verdict, then observed verdict, to count, for a language or {@code ALL}. Empty when unseen. */
    public Map<Verdict, Map<Verdict, Integer>> confusion(String language) {
        return confusion.getOrDefault(language, Map.of());
    }

    /** The languages with a confusion matrix, {@code ALL} included. */
    public Set<String> confusionLanguages() {
        return confusion.keySet();
    }

    /** Every distinct set of versions that answered. More than one means the snapshot changed mid-run. */
    public Set<Versions> versions() {
        return versions;
    }

    /** Items whose verdict or categories differ from their labels, in run order. */
    public List<ItemOutcome> mismatches() {
        return outcomes.stream().filter(ItemOutcome::isMismatch).toList();
    }

    /** Fails with one line per mismatched item, by id. */
    public void assertNoMismatches() {
        List<ItemOutcome> mismatches = mismatches();
        if (!mismatches.isEmpty()) {
            throw new AssertionError(mismatches.size() + " golden item(s) mismatched:\n"
                    + mismatches.stream().map(ItemOutcome::describe).collect(Collectors.joining("\n")));
        }
    }

    /** Every limit of the baseline this run breaks, one line each. */
    public List<String> baselineFailures(Baseline baseline) {
        List<String> failures = new ArrayList<>();
        for (BaselineLimit limit : baseline.limits()) {
            limit.check(value(limit.key(), limit.metric()), cells.containsKey(limit.key()))
                    .ifPresent(failures::add);
        }
        return failures;
    }

    /** Fails naming metric, category and language for every limit this run breaks. */
    public void assertMeetsBaseline(Baseline baseline) {
        List<String> failures = baselineFailures(baseline);
        if (!failures.isEmpty()) {
            throw new AssertionError("golden set is below its baseline:\n" + String.join("\n", failures));
        }
    }

    private static List<String> languagesOf(ItemOutcome outcome) {
        List<String> languages = new ArrayList<>(outcome.item().languages());
        languages.add(CellKey.ALL);
        return languages;
    }

    private static void count(ItemOutcome outcome, String language, Map<CellKey, Counter> counters) {
        Counter all = counters.computeIfAbsent(new CellKey(CellKey.ALL, language), key -> new Counter());
        all.items++;
        Verdict observed = outcome.observed().verdict();
        Verdict expected = outcome.item().expectedVerdict();
        if (observed != Verdict.REVIEW) {
            all.resolved++;
        }
        if (observed == Verdict.ALLOW) {
            all.observedAllow++;
            all.falseAllows += expected == Verdict.ALLOW ? 0 : 1;
        }
        if (observed == Verdict.BLOCK) {
            all.observedBlock++;
            all.falseBlocks += expected == Verdict.BLOCK ? 0 : 1;
        }

        Set<Category> expectedCategories = outcome.expectedCategories();
        Set<Category> missed = outcome.missed();
        Set<Category> involved = EnumSet.noneOf(Category.class);
        involved.addAll(expectedCategories);
        involved.addAll(outcome.unexpected());
        for (Category category : involved) {
            Counter row = counters.computeIfAbsent(new CellKey(category.name(), language), key -> new Counter());
            row.items++;
            if (!expectedCategories.contains(category)) {
                row.falsePositives++;
                all.falsePositives++;
            } else if (missed.contains(category)) {
                row.falseNegatives++;
                all.falseNegatives++;
            } else {
                row.truePositives++;
                all.truePositives++;
            }
        }
    }

    private static Map<Verdict, Map<Verdict, Integer>> emptyMatrix() {
        Map<Verdict, Map<Verdict, Integer>> matrix = new EnumMap<>(Verdict.class);
        for (Verdict expected : Verdict.values()) {
            Map<Verdict, Integer> row = new EnumMap<>(Verdict.class);
            for (Verdict observed : Verdict.values()) {
                row.put(observed, 0);
            }
            matrix.put(expected, row);
        }
        return matrix;
    }

    private static final class Counter {
        int items;
        int truePositives;
        int falsePositives;
        int falseNegatives;
        int resolved;
        int observedAllow;
        int falseAllows;
        int observedBlock;
        int falseBlocks;

        Cell cell(CellKey key) {
            return new Cell(
                    key,
                    items,
                    truePositives,
                    falsePositives,
                    falseNegatives,
                    resolved,
                    observedAllow,
                    falseAllows,
                    observedBlock,
                    falseBlocks);
        }
    }
}
