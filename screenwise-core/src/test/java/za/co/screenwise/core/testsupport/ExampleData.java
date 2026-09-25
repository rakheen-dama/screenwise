package za.co.screenwise.core.testsupport;

import java.io.IOException;
import java.io.Reader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import za.co.screenwise.core.EngineSnapshot;
import za.co.screenwise.core.SnapshotBuilder;
import za.co.screenwise.core.data.BenignVocabularyLoader;
import za.co.screenwise.core.data.LexiconLoader;
import za.co.screenwise.core.data.RestrictedNameLoader;
import za.co.screenwise.core.testsupport.goldenset.GoldenItem;
import za.co.screenwise.core.testsupport.goldenset.GoldenSetLoader;

/** The synthetic files in {@code data/examples}, loaded through the real loaders. */
public final class ExampleData {

    private static final Path EXAMPLES = DataDirectory.find().resolve("examples");

    private ExampleData() {}

    /** A snapshot of the example lexicon, restricted names and vocabulary, with the default profile. */
    public static SnapshotBuilder snapshotBuilder(long lexiconVersion) {
        try (Reader lexicon = open("lexicon-synthetic.csv");
                Reader names = open("restricted-names-synthetic.csv");
                Reader vocabulary = open("benign-vocab-synthetic.txt")) {
            return new SnapshotBuilder(lexiconVersion)
                    .lexicon(LexiconLoader.load("examples/lexicon-synthetic.csv", lexicon))
                    .restrictedNames(RestrictedNameLoader.load("examples/restricted-names-synthetic.csv", names))
                    .vocabularies(
                            List.of(BenignVocabularyLoader.load("examples/benign-vocab-synthetic.txt", vocabulary)));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public static EngineSnapshot snapshot(long lexiconVersion) {
        return snapshotBuilder(lexiconVersion).build();
    }

    /** The synthetic golden items. */
    public static List<GoldenItem> goldenItems() {
        try (Reader in = open("golden-set-synthetic.jsonl")) {
            return new GoldenSetLoader()
                    .parse("examples/golden-set-synthetic.jsonl", in)
                    .entriesOrThrow();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static Reader open(String name) throws IOException {
        return Files.newBufferedReader(EXAMPLES.resolve(name), StandardCharsets.UTF_8);
    }
}
