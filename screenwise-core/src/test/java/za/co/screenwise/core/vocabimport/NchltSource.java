package za.co.screenwise.core.vocabimport;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import za.co.screenwise.core.data.VocabularyKind;

/**
 * SADiLaR NCHLT text corpora (CC BY 2.5 South Africa): South African government text in the eleven
 * official languages. For each language we count the tokens of the CLEAN corpus ourselves and keep
 * the common ones under the language's {@link FrequencyList.Cutoff}. The corpus starts with a licence
 * block and marks each source document with an {@code <fn>} line; neither is counted.
 */
final class NchltSource implements VocabularySource {

    /** One language's corpus: its pin, tag, name as SADiLaR writes it, repository handle and cut-off. */
    record Corpus(String pin, String language, String name, int handle, FrequencyList.Cutoff cutoff) {

        String file() {
            return "words-" + language + "-nchlt.txt";
        }
    }

    /**
     * Every language gets the same rule: seen at least three times (a word met once or twice in
     * government text is as likely a typo or a split word), and no more than 50,000 words. The
     * resulting counts are in each file's header.
     */
    private static final FrequencyList.Cutoff CUTOFF = new FrequencyList.Cutoff(3, 50_000);

    static final List<Corpus> CORPORA = List.of(
            new Corpus("nchlt-af", "af", "Afrikaans", 293, CUTOFF),
            new Corpus("nchlt-en", "en", "English", 301, CUTOFF),
            new Corpus("nchlt-nr", "nr", "isiNdebele", 308, CUTOFF),
            new Corpus("nchlt-xh", "xh", "isiXhosa", 314, CUTOFF),
            new Corpus("nchlt-zu", "zu", "isiZulu", 321, CUTOFF),
            new Corpus("nchlt-nso", "nso", "Sepedi", 330, CUTOFF),
            new Corpus("nchlt-st", "st", "Sesotho", 336, CUTOFF),
            new Corpus("nchlt-tn", "tn", "Setswana", 343, CUTOFF),
            new Corpus("nchlt-ss", "ss", "Siswati", 348, CUTOFF),
            new Corpus("nchlt-ve", "ve", "Tshivenda", 357, CUTOFF),
            new Corpus("nchlt-ts", "ts", "Xitsonga", 364, CUTOFF));

    private final List<Corpus> corpora;

    NchltSource() {
        this(CORPORA);
    }

    NchltSource(List<Corpus> corpora) {
        this.corpora = List.copyOf(corpora);
    }

    @Override
    public String id() {
        return "nchlt";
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
            Archives.zipMember(inputs.file(corpus.pin()), NchltSource::isCleanCorpus, member -> {
                boolean[] inLicence = {false};
                boolean[] started = {false};
                Lines.forEach(member, StandardCharsets.UTF_8, line -> {
                    // The licence block sits between two rules of underscores before the first text line.
                    if (!started[0] && line.startsWith("____")) {
                        inLicence[0] = !inLicence[0];
                        return;
                    }
                    if (inLicence[0] || line.startsWith("<fn>") || line.isBlank()) {
                        return;
                    }
                    started[0] = true;
                    counted.add(line);
                });
            });
            List<String> notes = new ArrayList<>(VocabularySource.provenance("import-nchlt.sh", pin));
            notes.add(corpus.cutoff().describe(counted));
            files.add(new VocabularyFile(
                    corpus.file(),
                    VocabularyKind.WORD,
                    List.of(corpus.language()),
                    "SADiLaR NCHLT " + corpus.name() + " Text Corpora (https://hdl.handle.net/20.500.12185/"
                            + corpus.handle() + "), CLEAN corpus, government text; words counted by us",
                    "CC BY 2.5 ZA, https://creativecommons.org/licenses/by/2.5/za/; credit the South African"
                            + " Department of Arts and Culture and CTexT, North-West University (http://www.nwu.ac.za/ctext)",
                    notes,
                    counted.select(corpus.cutoff())));
        }
        return new Derived(files);
    }

    /**
     * The CLEAN corpus: {@code <lang>/2.Corpora/CORP.NCHLT.<lang>.CLEAN.2.0.txt}, or for English
     * {@code en/1.Corpus/CORP.NCHLT.eng.CLEAN.1.0.0.txt}.
     */
    static boolean isCleanCorpus(String member) {
        String name = member.substring(member.lastIndexOf('/') + 1);
        return name.startsWith("CORP.NCHLT.") && name.contains(".CLEAN.") && name.endsWith(".txt");
    }
}
