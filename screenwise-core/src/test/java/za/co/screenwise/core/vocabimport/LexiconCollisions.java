package za.co.screenwise.core.vocabimport;

import java.io.IOException;
import java.io.StringReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import za.co.screenwise.core.data.DataProblem;
import za.co.screenwise.core.data.DataSetValidator;

/**
 * Leaves out of an imported file every token that is a lexicon spelling, by the T-024
 * cross-dataset rule itself: the file and the lexicon go through {@link DataSetValidator}, and each
 * token its {@linkplain DataSetValidator#findings() findings} name is dropped. So an imported file
 * never produces a finding, and the rule cannot drift between import and validation. Collisions
 * are reported by entry id and rule, never by token: the tokens are lexicon spellings.
 */
final class LexiconCollisions {

    /** A token left out: the lexicon entry it collided with and how. */
    record Collision(String entryId, String rule) {}

    /**
     * The file with the colliding tokens removed, and what was removed.
     *
     * @param source the file as validation names it, {@code benign-vocab/<name>}
     */
    record Screened(String source, VocabularyFile kept, int tokensLeftOut, List<Collision> leftOut) {

        Screened {
            leftOut = List.copyOf(leftOut);
        }

        /**
         * One line for the import log: how many tokens were left out, the findings by rule, and the
         * entry ids, never a token.
         */
        String report() {
            if (leftOut.isEmpty()) {
                return source + ": no lexicon spellings left out";
            }
            Map<String, Long> byRule = leftOut.stream()
                    .collect(Collectors.groupingBy(Collision::rule, TreeMap::new, Collectors.counting()));
            Map<String, Long> byEntry = leftOut.stream()
                    .collect(Collectors.groupingBy(Collision::entryId, TreeMap::new, Collectors.counting()));
            return source + ": left out " + tokensLeftOut + " token(s) that are lexicon spellings ("
                    + byRule.entrySet().stream()
                            .map(entry -> entry.getValue() + " x " + entry.getKey())
                            .collect(Collectors.joining("; "))
                    + "); entries "
                    + byEntry.entrySet().stream()
                            .map(entry -> entry.getValue() == 1
                                    ? entry.getKey()
                                    : entry.getKey() + " (" + entry.getValue() + ")")
                            .collect(Collectors.joining(", "));
        }
    }

    /** Lexicon files as the validator names them (relative to {@code data/}), with their text. */
    private final Map<String, String> lexicon;

    private LexiconCollisions(Map<String, String> lexicon) {
        this.lexicon = new TreeMap<>(lexicon);
    }

    /** Every {@code lexicon/*.csv} of a data directory, read now. */
    static LexiconCollisions read(Path dataDirectory) {
        Map<String, String> files = new TreeMap<>();
        try (Stream<Path> listed = Files.list(dataDirectory.resolve("lexicon"))) {
            for (Path file : listed.filter(path -> path.getFileName().toString().endsWith(".csv"))
                    .toList()) {
                files.put("lexicon/" + file.getFileName(), Files.readString(file, StandardCharsets.UTF_8));
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return new LexiconCollisions(files);
    }

    /** The given lexicon files, keyed by their path relative to {@code data/}. */
    static LexiconCollisions of(Map<String, String> lexiconFiles) {
        return new LexiconCollisions(lexiconFiles);
    }

    /**
     * Screens one file.
     *
     * @throws IllegalStateException if the lexicon has problems, since the validator drops a row with
     *     a problem and its spellings would slip through; or if the file itself does not validate
     */
    Screened screen(VocabularyFile file) {
        return screen(file, "benign-vocab");
    }

    /** As {@link #screen(VocabularyFile)}, for a file that goes into {@code folder} under {@code data/}. */
    Screened screen(VocabularyFile file, String folder) {
        String source = folder + "/" + file.name();
        DataSetValidator validator = new DataSetValidator();
        try {
            for (Map.Entry<String, String> entry : lexicon.entrySet()) {
                validator.check(entry.getKey(), new StringReader(entry.getValue()));
            }
            validator.check(source, new StringReader(file.render()));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        List<DataProblem> problems = validator.problems();
        if (!problems.isEmpty()) {
            // Problems name file, line, id and rule only, never a value.
            throw new IllegalStateException("fix these before importing: "
                    + problems.stream().map(DataProblem::toString).collect(Collectors.joining("; ")));
        }
        Set<Integer> lines = new HashSet<>();
        List<Collision> leftOut = new ArrayList<>();
        for (DataProblem finding : validator.findings()) {
            if (finding.source().equals(source)) {
                lines.add(finding.line());
                leftOut.add(new Collision(finding.entryId().orElse("?"), finding.message()));
            }
        }
        List<String> kept = new ArrayList<>();
        List<String> tokens = file.tokens();
        for (int i = 0; i < tokens.size(); i++) {
            if (!lines.contains(file.headerLines() + 1 + i)) {
                kept.add(tokens.get(i));
            }
        }
        return new Screened(source, file.withTokens(kept), lines.size(), leftOut);
    }
}
