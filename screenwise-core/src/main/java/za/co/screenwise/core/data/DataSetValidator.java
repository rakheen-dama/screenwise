package za.co.screenwise.core.data;

import java.io.IOException;
import java.io.Reader;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Validates a whole {@code data/} tree, one file at a time: each file against the rules for its
 * {@link DataFileKind}, and ids across files, since an id is unique for life in its namespace
 * (lexicon ids, curated and candidate together; restricted-name ids).
 *
 * <p>The caller walks the tree and opens each file; this class never touches the file system.
 * Not thread-safe: one instance per run.
 */
public final class DataSetValidator {

    private final IdRegistry lexiconIds = new IdRegistry();
    private final IdRegistry restrictedNameIds = new IdRegistry();
    private final List<DataProblem> problems = new ArrayList<>();
    private int filesChecked;

    /**
     * Checks one file.
     *
     * @param relativePath the path relative to {@code data/}; it decides the rules and names the file in problems
     * @return what the file was taken to be
     */
    public DataFileKind check(String relativePath, Reader in) throws IOException {
        DataFileKind kind = DataFileKind.classify(relativePath);
        List<DataProblem> found = switch (kind) {
            case LEXICON ->
                LexiconLoader.parse(relativePath, in, Origin.CURATED, lexiconIds)
                        .problems();
            case LEXICON_CANDIDATE ->
                LexiconLoader.parse(relativePath, in, Origin.CANDIDATE, lexiconIds)
                        .problems();
            case RESTRICTED_NAMES ->
                RestrictedNameLoader.parse(relativePath, in, restrictedNameIds).problems();
            case BENIGN_VOCABULARY ->
                BenignVocabularyLoader.parse(relativePath, in, Origin.CURATED).problems();
            case BENIGN_VOCABULARY_CANDIDATE ->
                BenignVocabularyLoader.parse(relativePath, in, Origin.CANDIDATE).problems();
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

    /** Every problem found so far, in the order files were checked. */
    public List<DataProblem> problems() {
        return List.copyOf(problems);
    }

    /** How many files were validated (or reported as unrecognised); golden sets, docs and dot-files are not counted. */
    public int filesChecked() {
        return filesChecked;
    }
}
