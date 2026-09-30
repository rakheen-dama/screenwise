package za.co.screenwise.core.vocabimport;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import za.co.screenwise.core.EngineSnapshot;
import za.co.screenwise.core.engine.ScreeningResult;
import za.co.screenwise.core.engine.Verdict;
import za.co.screenwise.core.testsupport.DataDirectory;
import za.co.screenwise.core.testsupport.RepositoryData;
import za.co.screenwise.core.testsupport.goldenset.GoldenItem;
import za.co.screenwise.core.testsupport.goldenset.GoldenSetLoader;
import za.co.screenwise.core.vocab.Coverage;

/**
 * How much of the golden set the repository's benign vocabulary knows, and what the engine then
 * decides: {@code scripts/vocab/coverage.sh}, run before and after an import (T-044). Aggregates
 * by language only; it never prints item text or ids, since the curated items hold real terms.
 */
public final class GoldenSetCoverage {

    private GoldenSetCoverage() {}

    public static void main(String[] args) {
        EngineSnapshot snapshot = RepositoryData.snapshot(1);
        StringBuilder out = new StringBuilder();
        out.append("Benign vocabulary: ").append(snapshot.vocabulary().size()).append(" tokens indexed\n\n");
        out.append("Curated golden set (data/golden-set)\n\n")
                .append(report(GoldenSetLoader.loadAll(RepositoryData.goldenSet()), snapshot))
                .append('\n');
        out.append("Synthetic golden set (data/examples), on the same data\n\n")
                .append(report(GoldenSetLoader.loadAll(DataDirectory.find().resolve("examples")), snapshot));
        System.out.print(out);
    }

    /** Counts for one language, or for all. */
    private static final class Row {
        int items;
        long tokens;
        long known;
        int fullyKnown;
        int asExpected;
        final Map<Verdict, Integer> verdicts = new EnumMap<>(Verdict.class);

        void add(Coverage coverage, ScreeningResult result, GoldenItem item) {
            items++;
            tokens += coverage.words();
            known += coverage.known();
            if (coverage.words() > 0 && coverage.unknown() == 0) {
                fullyKnown++;
            }
            if (result.verdict() == item.expectedVerdict()) {
                asExpected++;
            }
            verdicts.merge(result.verdict(), 1, Integer::sum);
        }
    }

    /** A Markdown table, one row for all items and one per language label. */
    static String report(List<GoldenItem> items, EngineSnapshot snapshot) {
        Row all = new Row();
        Map<String, Row> byLanguage = new TreeMap<>();
        for (GoldenItem item : items) {
            Coverage coverage = snapshot.vocabulary()
                    .coverage(snapshot.normaliser().normalise(item.text()).getFirst());
            ScreeningResult result = snapshot.screen(item.request());
            all.add(coverage, result, item);
            for (String language : item.languages()) {
                byLanguage.computeIfAbsent(language, key -> new Row()).add(coverage, result, item);
            }
        }
        List<String> lines = new ArrayList<>();
        lines.add("| Language | Items | Tokens | Known | Known share | Items fully known | ALLOW | BLOCK | REVIEW"
                + " | As expected |");
        lines.add("| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |");
        lines.add(line("ALL", all));
        byLanguage.forEach((language, row) -> lines.add(line(language, row)));
        return String.join("\n", lines) + "\n";
    }

    private static String line(String language, Row row) {
        return "| " + language + " | " + row.items + " | " + row.tokens + " | " + row.known + " | "
                + share(row.known, row.tokens) + " | " + row.fullyKnown + " | "
                + row.verdicts.getOrDefault(Verdict.ALLOW, 0) + " | " + row.verdicts.getOrDefault(Verdict.BLOCK, 0)
                + " | " + row.verdicts.getOrDefault(Verdict.REVIEW, 0) + " | " + row.asExpected + " |";
    }

    private static String share(long part, long whole) {
        return whole == 0 ? "n/a" : String.format(Locale.ROOT, "%.1f%%", 100.0 * part / whole);
    }
}
