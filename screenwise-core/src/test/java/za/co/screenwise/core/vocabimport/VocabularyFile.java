package za.co.screenwise.core.vocabimport;

import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;
import java.util.regex.Pattern;
import za.co.screenwise.core.data.BenignVocabularyLoader;
import za.co.screenwise.core.data.VocabularyKind;

/**
 * One benign-vocabulary file as an importer writes it (data/benign-vocab/README.md): the four header
 * keys, then free comment lines recording where the input came from, then the tokens, sorted by
 * code unit and deduplicated so that the same input always renders the same bytes.
 *
 * @param name file name inside {@code data/benign-vocab/}
 * @param kind what the tokens are
 * @param languages language tags, as in the lexicon
 * @param source where the tokens came from, with the pinned version
 * @param licence the licence and its link
 * @param notes further header comments ({@code url: ...}, {@code sha256: ...}); never a header key
 * @param tokens the tokens, each one the loader accepts; sorted and deduplicated on construction
 */
record VocabularyFile(
        String name,
        VocabularyKind kind,
        List<String> languages,
        String source,
        String licence,
        List<String> notes,
        List<String> tokens) {

    private static final Pattern NAME = Pattern.compile("[a-z0-9]+(?:-[a-z0-9]+)*\\.txt");

    VocabularyFile {
        if (!NAME.matcher(name).matches()) {
            throw new IllegalArgumentException("vocabulary file name must be lower-case words joined by hyphens, .txt");
        }
        if (languages.isEmpty()) {
            throw new IllegalArgumentException("a vocabulary file needs at least one language");
        }
        languages = List.copyOf(languages);
        notes = List.copyOf(notes);
        for (String value : headerValues(languages, source, licence, notes)) {
            if (value.isBlank() || value.contains("\n") || value.contains("\r")) {
                throw new IllegalArgumentException("header values are single non-blank lines");
            }
        }
        for (String note : notes) {
            for (String key : BenignVocabularyLoader.HEADER_KEYS) {
                if (note.startsWith(key + ":")) {
                    throw new IllegalArgumentException("a note must not repeat the header key " + key);
                }
            }
        }
        TreeSet<String> sorted = new TreeSet<>(tokens);
        for (String token : sorted) {
            if (!TokenExtractor.isOneToken(token)) {
                // Never the token itself: sources may hold anything.
                throw new IllegalArgumentException("every token must be one lower-case token as input reads");
            }
        }
        tokens = List.copyOf(sorted);
    }

    private static List<String> headerValues(
            List<String> languages, String source, String licence, List<String> notes) {
        List<String> values = new ArrayList<>(notes);
        values.add(String.join("|", languages));
        values.add(source);
        values.add(licence);
        return values;
    }

    /** The same header with other tokens. */
    VocabularyFile withTokens(List<String> replacement) {
        return new VocabularyFile(name, kind, languages, source, licence, notes, replacement);
    }

    /** Lines before the first token. */
    int headerLines() {
        return 4 + notes.size();
    }

    /** The file's text: header, tokens, one per line, each line ending in a line feed. */
    String render() {
        StringBuilder text = new StringBuilder();
        text.append("# kind: ").append(kind.name()).append('\n');
        text.append("# languages: ").append(String.join("|", languages)).append('\n');
        text.append("# source: ").append(source).append('\n');
        text.append("# licence: ").append(licence).append('\n');
        for (String note : notes) {
            text.append("# ").append(note).append('\n');
        }
        for (String token : tokens) {
            text.append(token).append('\n');
        }
        return text.toString();
    }
}
