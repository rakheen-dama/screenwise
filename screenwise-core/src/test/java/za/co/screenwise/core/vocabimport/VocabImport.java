package za.co.screenwise.core.vocabimport;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import za.co.screenwise.core.testsupport.DataDirectory;

/**
 * Imports benign vocabulary from the approved sources: {@code scripts/vocab/run.sh <source>
 * [--refresh]}. Reads the pins from {@code scripts/vocab/pins.tsv}, fetches each pinned file into
 * the cache ({@code $SCREENWISE_VOCAB_CACHE}, default {@code ~/.cache/screenwise-vocab}), and writes
 * {@code data/benign-vocab/}. {@code --refresh} downloads what each source serves today and re-pins
 * it first. The log names files, counts and lexicon entry ids, never a token.
 */
public final class VocabImport {

    static final List<VocabularySource> SOURCES = List.of(
            new GeoNamesSource(),
            new OsmSource(),
            new WikidataNamesSource(),
            new NchltSource(),
            new LeipzigSource(),
            new HunspellSource());

    private VocabImport() {}

    public static void main(String[] args) throws IOException {
        if (args.length < 1 || args.length > 2 || (args.length == 2 && !args[1].equals("--refresh"))) {
            throw new IllegalArgumentException("usage: run.sh <" + String.join("|", ids()) + "|all> [--refresh]");
        }
        boolean refresh = args.length == 2;
        Path data = DataDirectory.find();
        Path pinsFile = pinsFile(data);
        Fetcher fetcher = Fetcher.overHttps(cache());
        LexiconCollisions lexicon = LexiconCollisions.read(data);
        for (VocabularySource source : select(args[0])) {
            Map<String, Pin> pins = new HashMap<>();
            Map<String, Path> files = new HashMap<>();
            for (String id : source.pins()) {
                Pin pin = Pins.parse(Files.readString(pinsFile, StandardCharsets.UTF_8))
                        .get(id);
                if (refresh) {
                    pin = fetcher.refresh(pin, LocalDate.now(ZoneOffset.UTC));
                    Files.writeString(
                            pinsFile,
                            Pins.parse(Files.readString(pinsFile, StandardCharsets.UTF_8))
                                    .with(pin)
                                    .render(),
                            StandardCharsets.UTF_8);
                }
                pins.put(id, pin);
                files.put(id, fetcher.fetch(pin));
            }
            List<String> log = VocabularyImport.run(
                    source, new VocabularySource.Inputs(pins, files), lexicon, data.resolve("benign-vocab"));
            System.out.println(source.id() + ":");
            log.forEach(line -> System.out.println("  " + line));
        }
    }

    static List<String> ids() {
        return SOURCES.stream().map(VocabularySource::id).toList();
    }

    static List<VocabularySource> select(String id) {
        if (id.equals("all")) {
            return SOURCES;
        }
        return List.of(SOURCES.stream()
                .filter(source -> source.id().equals(id))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("no source " + id + "; one of " + ids())));
    }

    static Path pinsFile(Path data) {
        return data.resolveSibling("scripts").resolve("vocab").resolve("pins.tsv");
    }

    private static Path cache() {
        String configured = System.getenv("SCREENWISE_VOCAB_CACHE");
        return configured != null && !configured.isBlank()
                ? Path.of(configured)
                : Path.of(System.getProperty("user.home"), ".cache", "screenwise-vocab");
    }
}
