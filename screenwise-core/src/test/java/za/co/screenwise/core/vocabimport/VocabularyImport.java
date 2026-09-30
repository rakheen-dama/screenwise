package za.co.screenwise.core.vocabimport;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Runs one source over its pinned inputs: derives its files, leaves out lexicon spellings, and
 * writes the result into a vocabulary directory. Returns the log lines, which name files, counts and
 * lexicon entry ids, never a token.
 */
final class VocabularyImport {

    private VocabularyImport() {}

    static List<String> run(
            VocabularySource source, VocabularySource.Inputs inputs, LexiconCollisions lexicon, Path directory)
            throws IOException {
        VocabularySource.Derived derived;
        try {
            derived = source.derive(inputs);
        } catch (IOException e) {
            throw new IOException(source.id() + ": " + e.getMessage(), e);
        }
        List<String> log = new ArrayList<>();
        derived.warnings().forEach(warning -> log.add("warning: " + warning));
        Files.createDirectories(directory);
        for (VocabularyFile file : derived.vocabularies()) {
            LexiconCollisions.Screened screened = lexicon.screen(file, source.folder());
            if (screened.kept().tokens().isEmpty()) {
                throw new IllegalStateException(file.name() + " has no tokens left; the loader refuses an empty file");
            }
            Files.writeString(directory.resolve(file.name()), screened.kept().render(), StandardCharsets.UTF_8);
            log.add("wrote " + file.name() + ": " + screened.kept().tokens().size() + " tokens");
            log.add("  " + screened.report());
        }
        for (Map.Entry<String, String> document : new TreeMap<>(derived.documents()).entrySet()) {
            Files.writeString(directory.resolve(document.getKey()), document.getValue(), StandardCharsets.UTF_8);
            log.add("wrote " + document.getKey());
        }
        return log;
    }
}
