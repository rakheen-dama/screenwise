package za.co.screenwise.core.data;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.Reader;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import za.co.screenwise.core.normalise.DefaultNormaliser;
import za.co.screenwise.core.normalise.Normaliser;
import za.co.screenwise.core.normalise.Words;

/**
 * Reads a benign vocabulary file (data/benign-vocab/README.md): a comment header, then one token
 * per line. Tokens have no id, so problems name the line only.
 */
public final class BenignVocabularyLoader {

    /** The header keys every file must carry. Other {@code # key: value} lines are ordinary comments. */
    public static final List<String> HEADER_KEYS = List.of("kind", "languages", "source", "licence");

    private static final Pattern HEADER_LINE = Pattern.compile("#\\s*([a-z_]+)\\s*:(.*)");
    private static final Pattern LANGUAGE_TAG = Pattern.compile("[a-z]{2,}(?:-[A-Za-z0-9]+)*");

    /**
     * The primary form alone: a line must read as one token the way input does. The engine indexes
     * through the snapshot's own normaliser, but the one-token rule depends only on {@code Words} and
     * the primary form, which every {@link DefaultNormaliser} shares, so there is no need to pass one in.
     */
    private static final Normaliser PRIMARY = new DefaultNormaliser(1);

    private BenignVocabularyLoader() {}

    /**
     * Parses a curated vocabulary file. The result holds one vocabulary when the file is valid and
     * none otherwise.
     */
    public static ParseResult<BenignVocabulary> parse(String source, Reader in) throws IOException {
        return parse(source, in, Origin.CURATED);
    }

    /**
     * Loads a curated vocabulary file for the engine.
     *
     * @throws DataValidationException if the file has any problem
     */
    public static BenignVocabulary load(String source, Reader in) throws IOException {
        return parse(source, in).entriesOrThrow().getFirst();
    }

    /** Candidate files may hold multi-word phrases, which reviewers split before they move them. */
    static ParseResult<BenignVocabulary> parse(String source, Reader in, Origin origin) throws IOException {
        return parse(source, in, origin, new LinkedHashMap<>());
    }

    /**
     * As {@link #parse(String, Reader, Origin)}, filling {@code tokens} with each accepted token and
     * its line, in file order, even when the file has problems.
     */
    static ParseResult<BenignVocabulary> parse(String source, Reader in, Origin origin, Map<String, Integer> tokens)
            throws IOException {
        Problems problems = new Problems(source);
        Map<String, String> header = new HashMap<>();
        BufferedReader lines = new BufferedReader(in);
        boolean inHeader = true;
        int tokenLines = 0;
        int number = 0;
        for (String line = lines.readLine(); line != null; line = lines.readLine()) {
            number++;
            if (number == 1 && line.startsWith("\uFEFF")) {
                line = line.substring(1);
            }
            if (line.startsWith("#")) {
                if (inHeader) {
                    readHeaderLine(line, number, header, problems);
                }
            } else if (!line.isEmpty()) {
                inHeader = false;
                tokenLines++;
                readToken(line, number, origin, tokens, problems);
            }
        }

        for (String key : HEADER_KEYS) {
            if (header.getOrDefault(key, "").isEmpty()) {
                problems.wholeFile("header needs # " + key + ":");
            }
        }
        VocabularyKind kind = null;
        String kindValue = header.getOrDefault("kind", "");
        if (!kindValue.isEmpty()) {
            try {
                kind = VocabularyKind.valueOf(kindValue);
            } catch (IllegalArgumentException e) {
                problems.wholeFile("kind has an unknown value");
            }
        }
        List<String> languages = languages(header.getOrDefault("languages", ""), problems);
        if (tokenLines == 0) {
            problems.wholeFile("file has no tokens");
        }

        if (problems.count() > 0 || kind == null) {
            return new ParseResult<>(List.of(), problems.all());
        }
        BenignVocabulary vocabulary = new BenignVocabulary(
                kind,
                languages,
                header.getOrDefault("source", ""),
                header.getOrDefault("licence", ""),
                List.copyOf(tokens.keySet()));
        return new ParseResult<>(List.of(vocabulary), problems.all());
    }

    private static void readHeaderLine(String line, int number, Map<String, String> header, Problems problems) {
        Matcher matcher = HEADER_LINE.matcher(line);
        if (!matcher.matches() || !HEADER_KEYS.contains(matcher.group(1))) {
            return;
        }
        String key = matcher.group(1);
        if (header.putIfAbsent(key, matcher.group(2).strip()) != null) {
            problems.add(number, Optional.empty(), "header key " + key + " appears twice");
        }
    }

    private static void readToken(
            String line, int number, Origin origin, Map<String, Integer> tokens, Problems problems) {
        if (!line.equals(line.strip())) {
            problems.add(number, Optional.empty(), "token has leading or trailing whitespace");
        } else if (!line.equals(line.toLowerCase(Locale.ROOT))) {
            problems.add(number, Optional.empty(), "token must be lower case");
        } else if (origin == Origin.CURATED && line.chars().anyMatch(Character::isWhitespace)) {
            problems.add(number, Optional.empty(), "one token per line; found a space");
        } else if (origin == Origin.CURATED
                && !Words.isSingleToken(PRIMARY.normalise(line).getFirst())) {
            problems.add(
                    number, Optional.empty(), "not one token as the engine reads input (data/benign-vocab/README.md)");
        } else {
            Integer first = tokens.putIfAbsent(line, number);
            if (first != null) {
                problems.add(number, Optional.empty(), "duplicate token; first on line " + first);
            }
        }
    }

    private static List<String> languages(String value, Problems problems) {
        if (value.isEmpty()) {
            return List.of();
        }
        List<String> tags = List.of(value.split("\\|", -1));
        if (!tags.stream().allMatch(tag -> LANGUAGE_TAG.matcher(tag).matches())) {
            problems.wholeFile("languages must be BCP 47 tags or lower-case variety names");
        }
        return tags;
    }
}
