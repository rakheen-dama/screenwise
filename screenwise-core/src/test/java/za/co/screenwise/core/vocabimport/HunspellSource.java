package za.co.screenwise.core.vocabimport;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.IllegalCharsetNameException;
import java.nio.charset.StandardCharsets;
import java.nio.charset.UnsupportedCharsetException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import za.co.screenwise.core.data.VocabularyKind;

/**
 * Hunspell dictionaries for South African languages, used as data (SOURCES.md): the stems of the
 * {@code .dic} file with their affix flags stripped, in the encoding the {@code .aff} file's
 * {@code SET} line names. The affixes are not expanded, so a list holds stems and whole words, not
 * every inflected form. Each dictionary's README, which carries its licence, is kept beside the list
 * as {@code LICENCE-<locale>-hunspell.md}, as the Afrikaans licence asks.
 *
 * <p>Afrikaans comes from the LibreOffice dictionaries repository at a pinned commit, three plain
 * files. The others are the Translate.org.za dictionaries as Mozilla publishes them, one add-on
 * package ({@code .xpi}, a zip) each.
 */
final class HunspellSource implements VocabularySource {

    /**
     * One dictionary.
     *
     * @param language the tag the list is filed under
     * @param locale the dictionary's own locale, which names the licence file
     * @param name how the source line names it
     * @param licence the licence as its README states it
     * @param dic pin of the {@code .dic} file, or of the add-on package holding all three files
     * @param aff pin of the {@code .aff} file, or the package
     * @param readme pin of the README, or the package
     */
    record Dictionary(
            String language, String locale, String name, String licence, String dic, String aff, String readme) {

        /** A dictionary packed as one add-on. */
        static Dictionary packaged(String language, String locale, String name, String licence, String pin) {
            return new Dictionary(language, locale, name, licence, pin, pin, pin);
        }

        String file() {
            return "words-" + language + "-hunspell.txt";
        }

        String licenceFile() {
            return "LICENCE-" + locale + "-hunspell.md";
        }

        List<String> pins() {
            return List.of(dic, aff, readme).stream().distinct().toList();
        }
    }

    private static final String TRANSLATE = "Translate.org.za Hunspell dictionary for ";
    private static final String LGPL_CC_BY =
            "LGPL 2.1, parts CC BY 2.5 ZA (CTexT) and public domain, per the README" + " kept as ";

    static final List<Dictionary> DICTIONARIES = List.of(
            new Dictionary(
                    "af",
                    "af_ZA",
                    "LibreOffice dictionaries af_ZA (Translate.org.za Afrikaans spellchecker)",
                    "LGPL 2.1, parts BSD and public domain, per the README kept as LICENCE-af_ZA-hunspell.md;"
                            + " used as data",
                    "hunspell-af-dic",
                    "hunspell-af-aff",
                    "hunspell-af-readme"),
            Dictionary.packaged(
                    "zu",
                    "zu_ZA",
                    TRANSLATE + "isiZulu (Mozilla add-on zulu-spell-checker 20110323.3resigned1)",
                    "GPL (word lists public domain, used with permission or GPL; affix file GPL), per the README kept"
                            + " as LICENCE-zu_ZA-hunspell.md; used as data, not copied verbatim",
                    "hunspell-zu"),
            Dictionary.packaged(
                    "xh",
                    "xh_ZA",
                    TRANSLATE + "isiXhosa (Mozilla add-on xhosa-spell-checker 20110323.3resigned1)",
                    LGPL_CC_BY + "LICENCE-xh_ZA-hunspell.md; used as data",
                    "hunspell-xh"),
            Dictionary.packaged(
                    "st",
                    "st_ZA",
                    TRANSLATE + "Sesotho (Mozilla add-on southern-sotho-spell-checker 20110323.3resigned1)",
                    LGPL_CC_BY + "LICENCE-st_ZA-hunspell.md; used as data",
                    "hunspell-st"),
            Dictionary.packaged(
                    "nso",
                    "nso_ZA",
                    TRANSLATE + "Sepedi (Mozilla add-on northern-sotho-spell-checker 20110323.3resigned1)",
                    "LGPL 2.1 and public domain, per the README kept as LICENCE-nso_ZA-hunspell.md; used as data",
                    "hunspell-nso"),
            Dictionary.packaged(
                    "tn",
                    "tn_ZA",
                    "Setswana Hunspell dictionary by Thapelo J. Otlogetswe and Kevin P. Scannell (Mozilla add-on"
                            + " tswana-spell-checker 20150904.2resigned1)",
                    "GPL 3.0 or later, per the README kept as LICENCE-tn_ZA-hunspell.md; used as data, not copied"
                            + " verbatim",
                    "hunspell-tn"),
            Dictionary.packaged(
                    "ss",
                    "ss_ZA",
                    TRANSLATE + "Siswati (Mozilla add-on swati-spell-checker 20110323.3resigned1)",
                    LGPL_CC_BY + "LICENCE-ss_ZA-hunspell.md; used as data",
                    "hunspell-ss"),
            Dictionary.packaged(
                    "ve",
                    "ve_ZA",
                    TRANSLATE + "Tshivenda (Mozilla add-on venda-spell-checker 20110323.3resigned1)",
                    "LGPL 2.1 and public domain, per the README kept as LICENCE-ve_ZA-hunspell.md; used as data",
                    "hunspell-ve"),
            Dictionary.packaged(
                    "ts",
                    "ts_ZA",
                    TRANSLATE + "Xitsonga (Mozilla add-on tsonga-spell-checker 20110323.3resigned1)",
                    LGPL_CC_BY + "LICENCE-ts_ZA-hunspell.md; used as data",
                    "hunspell-ts"),
            Dictionary.packaged(
                    "nr",
                    "nr_ZA",
                    TRANSLATE + "isiNdebele (Mozilla add-on ndebele-south-spell-checker 20110323.3resigned1)",
                    LGPL_CC_BY + "LICENCE-nr_ZA-hunspell.md; used as data",
                    "hunspell-nr"));

    private static final Pattern SET = Pattern.compile("(?m)^SET\\s+(\\S+)");
    private static final Pattern ISO_8859 = Pattern.compile("(?i)ISO-?8859-(\\d+)");

    private final List<Dictionary> dictionaries;

    HunspellSource() {
        this(DICTIONARIES);
    }

    HunspellSource(List<Dictionary> dictionaries) {
        this.dictionaries = List.copyOf(dictionaries);
    }

    @Override
    public String id() {
        return "hunspell";
    }

    @Override
    public List<String> pins() {
        return dictionaries.stream()
                .flatMap(dictionary -> dictionary.pins().stream())
                .toList();
    }

    @Override
    public Derived derive(Inputs inputs) throws IOException {
        List<VocabularyFile> files = new ArrayList<>();
        Map<String, String> documents = new TreeMap<>();
        for (Dictionary dictionary : dictionaries) {
            Charset charset = charset(new String(
                    read(inputs, dictionary.aff(), name -> name.endsWith(".aff")), StandardCharsets.ISO_8859_1));
            byte[] dic = read(inputs, dictionary.dic(), name -> name.endsWith(".dic"));
            List<String> tokens = new ArrayList<>();
            Lines.forEach(
                    new ByteArrayInputStream(dic), charset, line -> TokenExtractor.tokens(stem(line), tokens::add));
            byte[] readme = read(inputs, dictionary.readme(), name -> name.contains("README"));
            documents.put(dictionary.licenceFile(), text(readme));
            Pin[] pins = dictionary.pins().stream().map(inputs::pin).toArray(Pin[]::new);
            files.add(new VocabularyFile(
                    dictionary.file(),
                    VocabularyKind.WORD,
                    List.of(dictionary.language()),
                    dictionary.name() + ", stems of the .dic file with affix flags stripped",
                    dictionary.licence(),
                    VocabularySource.provenance("import-hunspell.sh", pins),
                    tokens));
        }
        return new Derived(files, documents);
    }

    /** The pinned file, or its member when the pin is an add-on package. */
    private static byte[] read(Inputs inputs, String pin, Predicate<String> member) throws IOException {
        Path file = inputs.file(pin);
        if (!inputs.pin(pin).url().getPath().endsWith(".xpi")) {
            return Files.readAllBytes(file);
        }
        byte[][] found = new byte[1][];
        Archives.zipMember(
                file, name -> !name.startsWith("META-INF/") && member.test(name), in -> found[0] = in.readAllBytes());
        return found[0];
    }

    /**
     * The word of one {@code .dic} line: up to the first unescaped slash (the affix flags) or tab (the
     * morphology), with {@code \/} read as a slash. The first line, the entry count, holds no word.
     */
    static String stem(String line) {
        if (line.chars().allMatch(Character::isDigit)) {
            return "";
        }
        StringBuilder word = new StringBuilder();
        // By char is safe: the delimiters are ASCII, and no half of a surrogate pair equals one.
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (c == '\\' && i + 1 < line.length() && line.charAt(i + 1) == '/') {
                word.append('/');
                i++;
            } else if (c == '/' || c == '\t') {
                break;
            } else {
                word.append(c);
            }
        }
        return word.toString();
    }

    /** The encoding a {@code .aff} file's {@code SET} line names; ISO 8859-1 when it names none, as in Hunspell. */
    static Charset charset(String aff) {
        Matcher set = SET.matcher(aff);
        if (!set.find()) {
            return StandardCharsets.ISO_8859_1;
        }
        String name = set.group(1);
        Matcher iso = ISO_8859.matcher(name);
        try {
            return Charset.forName(iso.matches() ? "ISO-8859-" + iso.group(1) : name);
        } catch (IllegalCharsetNameException | UnsupportedCharsetException e) {
            throw new IllegalArgumentException("the .aff file names an encoding the JDK does not know", e);
        }
    }

    /** A README as text: UTF-8 when it is valid UTF-8, otherwise ISO 8859-1, which reads any byte. */
    static String text(byte[] bytes) {
        try {
            return StandardCharsets.UTF_8
                    .newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(bytes))
                    .toString();
        } catch (CharacterCodingException e) {
            return new String(bytes, StandardCharsets.ISO_8859_1);
        }
    }
}
