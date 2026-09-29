package za.co.screenwise.core.data;

import java.io.IOException;
import java.io.Reader;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import za.co.screenwise.core.normalise.DefaultNormaliser;
import za.co.screenwise.core.normalise.NormalisedText;
import za.co.screenwise.core.normalise.Normaliser;

/**
 * Validates a whole {@code data/} tree, one file at a time: each file against the rules for its
 * {@link DataFileKind}, and ids across files, since an id is unique for life in its namespace
 * (lexicon ids, curated and candidate together; restricted-name ids).
 *
 * <p>Across files it also looks for {@linkplain #findings() benign tokens that are lexicon
 * spellings}, whatever order the files come in. For that it keeps every vocabulary token and its
 * line for the run: about 100 MB at 2 million tokens, acceptable for a batch tool. And it refuses
 * a spelling that is ACTIVE both in a universal entry ({@code all.csv}) and in any other entry,
 * since a spelling belongs in {@code all.csv} or in one language file, not both.
 *
 * <p>The caller walks the tree and opens each file; this class never touches the file system.
 * Not thread-safe: one instance per run.
 */
public final class DataSetValidator {

    private static final Normaliser PRIMARY = new DefaultNormaliser(1);

    private final IdRegistry lexiconIds = new IdRegistry();
    private final IdRegistry restrictedNameIds = new IdRegistry();
    private final List<DataProblem> problems = new ArrayList<>();
    private final List<TokenLines> vocabularies = new ArrayList<>();
    private final List<LexiconEntry> lexicon = new ArrayList<>();
    private int filesChecked;

    /** One vocabulary file's tokens and the line each is on. */
    private record TokenLines(String source, Map<String, Integer> lines) {}

    /** A lexicon entry that spells a word, the spelling's primary form, and how. */
    private record Spelling(String entryId, String primary, String message) {}

    /**
     * Checks one file.
     *
     * @param relativePath the path relative to {@code data/}; it decides the rules and names the file in problems
     * @return what the file was taken to be
     */
    public DataFileKind check(String relativePath, Reader in) throws IOException {
        DataFileKind kind = DataFileKind.classify(relativePath);
        List<DataProblem> found = switch (kind) {
            case LEXICON -> lexicon(LexiconLoader.parse(relativePath, in, Origin.CURATED, lexiconIds));
            case LEXICON_CANDIDATE -> lexicon(LexiconLoader.parse(relativePath, in, Origin.CANDIDATE, lexiconIds));
            case RESTRICTED_NAMES ->
                RestrictedNameLoader.parse(relativePath, in, restrictedNameIds).problems();
            case BENIGN_VOCABULARY -> vocabulary(relativePath, in, Origin.CURATED);
            case BENIGN_VOCABULARY_CANDIDATE -> vocabulary(relativePath, in, Origin.CANDIDATE);
            case UNRECOGNISED ->
                List.of(new DataProblem(
                        relativePath, 0, Optional.empty(), "not a recognised data file; see data/README.md"));
            // Golden sets are the T-005 harness's to validate.
            case GOLDEN_SET, GOLDEN_SET_BASELINE, DOCUMENTATION, IGNORED -> List.of();
        };
        if (kind != DataFileKind.GOLDEN_SET
                && kind != DataFileKind.GOLDEN_SET_BASELINE
                && kind != DataFileKind.DOCUMENTATION
                && kind != DataFileKind.IGNORED) {
            filesChecked++;
        }
        problems.addAll(found);
        return kind;
    }

    private List<DataProblem> lexicon(ParseResult<LexiconEntry> result) {
        lexicon.addAll(result.entries());
        return result.problems();
    }

    private List<DataProblem> vocabulary(String source, Reader in, Origin origin) throws IOException {
        Map<String, Integer> lines = new LinkedHashMap<>();
        List<DataProblem> found =
                BenignVocabularyLoader.parse(source, in, origin, lines).problems();
        vocabularies.add(new TokenLines(source, lines));
        return found;
    }

    /**
     * Benign tokens that are also the term or a variant of a lexicon entry that is not retired,
     * curated and candidate files alike, compared as written after NFC (so a composed and a
     * decomposed spelling meet). Each names the vocabulary file, the
     * token's line and the entry id, never the token. These are findings, not problems: when both
     * apply the lexicon wins (data/benign-vocab/README.md), so they are reported for reviewers and
     * importers to act on and do not fail validation. A universal entry's finding says it is
     * expected: that term is blocked by design wherever the vocabulary lists it. In the order the
     * vocabulary files were checked, then by line.
     *
     * <p>A token that differs from a spelling but is the same word once both lose their marks (as
     * the normaliser's diacritics step drops them) is a finding too: the lexicon matches it as a
     * derived reading, so the marks no longer keep the innocent word apart. Never expected, since
     * the token is not the spelling.
     */
    public List<DataProblem> findings() {
        Map<String, List<Spelling>> bySpelling = new HashMap<>();
        Map<String, List<Spelling>> withoutMarks = new HashMap<>();
        for (LexiconEntry entry : lexicon) {
            if (entry.status() == EntryStatus.RETIRED) {
                continue;
            }
            // A universal term is blocked even where it is an ordinary word, so its finding is expected.
            String kind = entry.isUniversal() ? "universal lexicon entry" : "lexicon entry";
            String expected = entry.isUniversal() ? "; expected, the term is blocked in every language" : "";
            index(
                    bySpelling,
                    withoutMarks,
                    entry.id(),
                    entry.term(),
                    "token is also the term of this " + kind,
                    expected);
            for (String variant : entry.variants()) {
                index(
                        bySpelling,
                        withoutMarks,
                        entry.id(),
                        variant,
                        "token is also a variant of this " + kind,
                        expected);
            }
        }
        List<DataProblem> findings = new ArrayList<>();
        for (TokenLines vocabulary : vocabularies) {
            vocabulary.lines().forEach((token, line) -> {
                for (Spelling spelling : bySpelling.getOrDefault(nfc(token), List.of())) {
                    findings.add(new DataProblem(
                            vocabulary.source(), line, Optional.of(spelling.entryId()), spelling.message()));
                }
                NormalisedText primary = PRIMARY.normalise(token).getFirst();
                for (Spelling spelling :
                        withoutMarks.getOrDefault(PRIMARY.withoutMarks(primary).text(), List.of())) {
                    if (!spelling.primary().equals(primary.text())) {
                        findings.add(new DataProblem(
                                vocabulary.source(), line, Optional.of(spelling.entryId()), spelling.message()));
                    }
                }
            });
        }
        return List.copyOf(findings);
    }

    private static void index(
            Map<String, List<Spelling>> bySpelling,
            Map<String, List<Spelling>> withoutMarks,
            String entryId,
            String spelling,
            String message,
            String expected) {
        NormalisedText primary = PRIMARY.normalise(spelling).getFirst();
        bySpelling
                .computeIfAbsent(nfc(spelling), key -> new ArrayList<>())
                .add(new Spelling(entryId, primary.text(), message + expected));
        withoutMarks
                .computeIfAbsent(PRIMARY.withoutMarks(primary).text(), key -> new ArrayList<>())
                .add(new Spelling(entryId, primary.text(), message + " once marks are dropped"));
    }

    private static String nfc(String text) {
        return Normalizer.normalize(text, Normalizer.Form.NFC);
    }

    /**
     * Every problem found so far, in the order files were checked, then each ACTIVE entry that shares
     * a spelling (term or variant, compared after NFC) with an ACTIVE universal entry, at that entry's
     * line and naming the universal entry's id.
     */
    public List<DataProblem> problems() {
        List<DataProblem> all = new ArrayList<>(problems);
        all.addAll(universalClashes());
        return List.copyOf(all);
    }

    private List<DataProblem> universalClashes() {
        Map<String, String> universalIds = new HashMap<>();
        for (LexiconEntry entry : lexicon) {
            if (entry.status() == EntryStatus.ACTIVE && entry.isUniversal()) {
                spellings(entry).forEach(spelling -> universalIds.putIfAbsent(spelling, entry.id()));
            }
        }
        if (universalIds.isEmpty()) {
            return List.of();
        }
        List<DataProblem> clashes = new ArrayList<>();
        for (LexiconEntry entry : lexicon) {
            if (entry.status() != EntryStatus.ACTIVE || entry.isUniversal()) {
                continue;
            }
            Set<String> clashing = new LinkedHashSet<>();
            for (String spelling : spellings(entry)) {
                String universalId = universalIds.get(spelling);
                if (universalId != null) {
                    clashing.add(universalId);
                }
            }
            // Only rows without problems are kept, and every one of those registered its id.
            IdRegistry.Location at = Objects.requireNonNull(lexiconIds.where(entry.id()));
            for (String universalId : clashing) {
                clashes.add(new DataProblem(
                        at.source(),
                        at.line(),
                        Optional.of(entry.id()),
                        "a spelling is also ACTIVE in universal entry " + universalId
                                + "; keep it in all.csv or in one language file, not both"));
            }
        }
        return clashes;
    }

    private static List<String> spellings(LexiconEntry entry) {
        List<String> spellings = new ArrayList<>();
        spellings.add(nfc(entry.term()));
        entry.variants().forEach(variant -> spellings.add(nfc(variant)));
        return spellings;
    }

    /** How many files were validated (or reported as unrecognised); golden sets, docs and dot-files are not counted. */
    public int filesChecked() {
        return filesChecked;
    }
}
