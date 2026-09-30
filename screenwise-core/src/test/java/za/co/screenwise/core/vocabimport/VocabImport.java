package za.co.screenwise.core.vocabimport;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import za.co.screenwise.core.testsupport.DataDirectory;

/**
 * Imports benign vocabulary from the approved sources: {@code scripts/vocab/run.sh <source>
 * [--refresh]}. Reads the pins from {@code scripts/vocab/pins.tsv}, fetches each pinned file into
 * the cache ({@code $SCREENWISE_VOCAB_CACHE}, default {@code ~/.cache/screenwise-vocab}), and writes
 * {@code data/benign-vocab/}. {@code --refresh} downloads what each source serves today and re-pins
 * it first. {@code $SCREENWISE_VOCAB_CONTACT}, if set, is added to the User-Agent as a contact.
 * The log names files, counts and lexicon entry ids, never a token.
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
        Path data = DataDirectory.find();
        List<String> log = run(
                select(args[0]),
                pinsFile(data),
                Fetcher.overHttps(cache(), Optional.ofNullable(System.getenv("SCREENWISE_VOCAB_CONTACT"))),
                LexiconCollisions.read(data),
                data,
                args.length == 2 ? Optional.of(LocalDate.now(ZoneOffset.UTC)) : Optional.empty());
        log.forEach(System.out::println);
    }

    /**
     * Imports each source in turn. With {@code refreshOn}, each of a source's inputs is downloaded
     * again and re-pinned with that day, and {@code pins.tsv} is rewritten only once the source's
     * files are written, so the pins never name inputs the committed lists did not come from. Each
     * source writes into its {@link VocabularySource#folder()} under {@code data}.
     */
    static List<String> run(
            List<VocabularySource> sources,
            Path pinsFile,
            Fetcher fetcher,
            LexiconCollisions lexicon,
            Path data,
            Optional<LocalDate> refreshOn)
            throws IOException {
        List<String> log = new ArrayList<>();
        for (VocabularySource source : sources) {
            Pins pins = Pins.parse(Files.readString(pinsFile, StandardCharsets.UTF_8));
            Map<String, Pin> used = new HashMap<>();
            Map<String, Path> files = new HashMap<>();
            for (String id : source.pins()) {
                Pin pin = pins.get(id);
                if (refreshOn.isPresent()) {
                    pin = fetcher.refresh(pin, refreshOn.get());
                    pins = pins.with(pin);
                }
                used.put(id, pin);
                files.put(id, fetcher.fetch(pin));
            }
            List<String> written = VocabularyImport.run(
                    source, new VocabularySource.Inputs(used, files), lexicon, data.resolve(source.folder()));
            if (refreshOn.isPresent()) {
                Files.writeString(pinsFile, pins.render(), StandardCharsets.UTF_8);
            }
            log.add(source.id() + ":");
            written.forEach(line -> log.add("  " + line));
        }
        return log;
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
