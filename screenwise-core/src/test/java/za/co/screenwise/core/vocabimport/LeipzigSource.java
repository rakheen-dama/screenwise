package za.co.screenwise.core.vocabimport;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import za.co.screenwise.core.data.VocabularyKind;

/**
 * Leipzig Corpora Collection, downloadable corpora (CC BY): web and news sentences per language. We
 * count the tokens of the sentences file ourselves; the ready-made frequency data of the Leipzig web
 * service is CC BY-NC and excluded (SOURCES.md), and so is the {@code -words.txt} member, which is
 * the same data.
 */
final class LeipzigSource implements VocabularySource {

    /** One corpus: its pin, the language tag we file it under, the corpus name, and its cut-off. */
    record Corpus(String pin, String language, String name, FrequencyList.Cutoff cutoff) {

        String file() {
            return "words-" + language + "-leipzig.txt";
        }

        String sentences() {
            return name + "-sentences.txt";
        }
    }

    /**
     * Seen at least three times, as for NCHLT. The two corpora of a million web sentences are capped
     * at the 30,000 most frequent words: past that, web text is mostly misspellings, run-together
     * words and names that other lists cover better. The smaller corpora never reach their cap.
     */
    static final List<Corpus> CORPORA = List.of(
            new Corpus("leipzig-afr", "af", "afr_mixed_2019_1M", new FrequencyList.Cutoff(3, 30_000)),
            new Corpus("leipzig-eng-za", "en", "eng-za_web_2019_1M", new FrequencyList.Cutoff(3, 30_000)),
            new Corpus("leipzig-zul", "zu", "zul_mixed_2014_100K", new FrequencyList.Cutoff(3, 50_000)),
            new Corpus("leipzig-xho", "xh", "xho_mixed_2016_30K", new FrequencyList.Cutoff(3, 50_000)),
            new Corpus("leipzig-nso", "nso", "nso_mixed_2013_10K", new FrequencyList.Cutoff(3, 50_000)));

    private final List<Corpus> corpora;

    LeipzigSource() {
        this(CORPORA);
    }

    LeipzigSource(List<Corpus> corpora) {
        this.corpora = List.copyOf(corpora);
    }

    @Override
    public String id() {
        return "leipzig";
    }

    /**
     * Candidates, not active vocabulary: the owner chose to keep the web-corpus lists out of the engine
     * (inbox, 2026-10-01, option D). They add no correct ALLOW on the golden set and three false ones.
     */
    @Override
    public String folder() {
        return "candidates/leipzig";
    }

    @Override
    public List<String> pins() {
        return corpora.stream().map(Corpus::pin).toList();
    }

    @Override
    public Derived derive(Inputs inputs) throws IOException {
        List<VocabularyFile> files = new ArrayList<>();
        for (Corpus corpus : corpora) {
            Pin pin = inputs.pin(corpus.pin());
            FrequencyList counted = new FrequencyList();
            Archives.tarGzMember(
                    inputs.file(corpus.pin()),
                    // Newer archives put the files in a folder named after the corpus, older ones do not.
                    member -> member.equals(corpus.sentences()) || member.endsWith("/" + corpus.sentences()),
                    member -> Lines.forEach(member, StandardCharsets.UTF_8, line -> {
                        int tab = line.indexOf('\t');
                        counted.add(tab < 0 ? line : line.substring(tab + 1));
                    }));
            List<String> notes = new ArrayList<>(VocabularySource.provenance("import-leipzig.sh", pin));
            notes.add(corpus.cutoff().describe(counted));
            files.add(new VocabularyFile(
                    corpus.file(),
                    VocabularyKind.WORD,
                    List.of(corpus.language()),
                    "Leipzig Corpora Collection, " + corpus.name() + " (sentences); words counted by us",
                    "CC BY, https://wortschatz.uni-leipzig.de/en/usage; credit the Leipzig Corpora Collection"
                            + " (Goldhahn, Eckart and Quasthoff 2012)",
                    notes,
                    counted.select(corpus.cutoff())));
        }
        return new Derived(files);
    }
}
