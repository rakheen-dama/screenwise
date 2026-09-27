package za.co.screenwise.core.data;

import java.io.IOException;
import java.io.Reader;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Validates a whole {@code data/} tree, one file at a time: each file against the rules for its
 * {@link DataFileKind}, and ids across files, since an id is unique for life in its namespace
 * (lexicon ids, curated and candidate together; restricted-name ids).
 *
 * <p>Across files it also looks for {@linkplain #findings() benign tokens that are lexicon
 * spellings}, whatever order the files come in. For that it keeps every vocabulary token and its
 * line for the run: about 100 MB at 2 million tokens, acceptable for a batch tool.
 *
 * <p>The caller walks the tree and opens each file; this class never touches the file system.
 * Not thread-safe: one instance per run.
 */
public final class DataSetValidator {

    private final IdRegistry lexiconIds = new IdRegistry();
    private final IdRegistry restrictedNameIds = new IdRegistry();
    private final List<DataProblem> problems = new ArrayList<>();
    private final List<TokenLines> vocabularies = new ArrayList<>();
    private final List<LexiconEntry> lexicon = new ArrayList<>();
    private int filesChecked;

    /** One vocabulary file's tokens and the line each is on. */
    private record TokenLines(String source, Map<String, Integer> lines) {}

    /** A lexicon entry that spells a word, and how. */
    private record Spelling(String entryId, String message) {}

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
     * importers to act on and do not fail validation. In the order the vocabulary files were checked,
     * then by line.
     */
    public List<DataProblem> findings() {
        Map<String, List<Spelling>> bySpelling = new HashMap<>();
        for (LexiconEntry entry : lexicon) {
            if (entry.status() == EntryStatus.RETIRED) {
                continue;
            }
            bySpelling
                    .computeIfAbsent(nfc(entry.term()), spelling -> new ArrayList<>())
                    .add(new Spelling(entry.id(), "token is also the term of this lexicon entry"));
            for (String variant : entry.variants()) {
                bySpelling
                        .computeIfAbsent(nfc(variant), spelling -> new ArrayList<>())
                        .add(new Spelling(entry.id(), "token is also a variant of this lexicon entry"));
            }
        }
        List<DataProblem> findings = new ArrayList<>();
        for (TokenLines vocabulary : vocabularies) {
            vocabulary.lines().forEach((token, line) -> {
                for (Spelling spelling : bySpelling.getOrDefault(nfc(token), List.of())) {
                    findings.add(new DataProblem(
                            vocabulary.source(), line, Optional.of(spelling.entryId()), spelling.message()));
                }
            });
        }
        return List.copyOf(findings);
    }

    private static String nfc(String text) {
        return Normalizer.normalize(text, Normalizer.Form.NFC);
    }

    /** Every problem found so far, in the order files were checked. */
    public List<DataProblem> problems() {
        return List.copyOf(problems);
    }

    /** How many files were validated (or reported as unrecognised); golden sets, docs and dot-files are not counted. */
    public int filesChecked() {
        return filesChecked;
    }
}
