package za.co.screenwise.core.data;

import java.util.regex.Pattern;

/**
 * What a file under {@code data/} is, decided from its path alone. Every file is something:
 * a format that is validated, a golden set or its baseline (validated by the golden-set harness in
 * test support, which needs a JSON parser that core main does not have),
 * documentation, an ignored dot-file, or unrecognised, which validation reports so that nothing
 * slips past it.
 */
public enum DataFileKind {
    LEXICON,
    LEXICON_CANDIDATE,
    RESTRICTED_NAMES,
    BENIGN_VOCABULARY,
    BENIGN_VOCABULARY_CANDIDATE,
    GOLDEN_SET,
    /** {@code golden-set/baseline.json}: the limits the golden set must meet, validated by the harness. */
    GOLDEN_SET_BASELINE,
    DOCUMENTATION,
    IGNORED,
    UNRECOGNISED;

    private static final Pattern LEXICON_PATH = Pattern.compile("lexicon/[^/]+\\.csv|examples/lexicon-[^/]+\\.csv");
    private static final Pattern RESTRICTED_PATH =
            Pattern.compile("restricted-names/[^/]+\\.csv|examples/restricted-names-[^/]+\\.csv");
    private static final Pattern VOCABULARY_PATH =
            Pattern.compile("benign-vocab/[^/]+\\.txt|examples/benign-vocab-[^/]+\\.txt");
    private static final Pattern GOLDEN_SET_PATH =
            // File names are printed in problems, so they have a closed shape.
            Pattern.compile("golden-set/[a-z0-9-]{1,64}\\.jsonl|examples/golden-set-[a-z0-9-]{1,64}\\.jsonl");

    /**
     * Classifies a path relative to {@code data/}, with {@code /} or {@code \} as the separator.
     */
    public static DataFileKind classify(String relativePath) {
        String path = relativePath.replace('\\', '/');
        String name = path.substring(path.lastIndexOf('/') + 1);
        if (name.startsWith(".")) {
            return IGNORED;
        }
        if (name.endsWith(".md")) {
            return DOCUMENTATION;
        }
        if (path.equals("golden-set/baseline.json")) {
            return GOLDEN_SET_BASELINE;
        }
        if (path.startsWith("candidates/")) {
            if (name.endsWith(".csv")) {
                return LEXICON_CANDIDATE;
            }
            return name.endsWith(".txt") ? BENIGN_VOCABULARY_CANDIDATE : UNRECOGNISED;
        }
        if (LEXICON_PATH.matcher(path).matches()) {
            return LEXICON;
        }
        if (RESTRICTED_PATH.matcher(path).matches()) {
            return RESTRICTED_NAMES;
        }
        if (VOCABULARY_PATH.matcher(path).matches()) {
            return BENIGN_VOCABULARY;
        }
        return GOLDEN_SET_PATH.matcher(path).matches() ? GOLDEN_SET : UNRECOGNISED;
    }
}
