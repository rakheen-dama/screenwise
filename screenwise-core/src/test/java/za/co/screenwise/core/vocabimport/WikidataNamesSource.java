package za.co.screenwise.core.vocabimport;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import za.co.screenwise.core.data.VocabularyKind;

/**
 * Wikidata (CC0): the given names and family names borne by people with South African citizenship,
 * as each name item writes itself (its native label, P1705). The query is
 * {@code scripts/vocab/wikidata-names.rq}; the pinned input is its JSON answer. Being borne by a
 * South African is the filter the task asks for: "names used in South Africa".
 */
final class WikidataNamesSource implements VocabularySource {

    static final String PIN = "wikidata-names-za";
    static final String FIRST_NAMES = "names-first-za-wikidata.txt";
    static final String SURNAMES = "names-surnames-za-wikidata.txt";

    /** Names are shared across communities; the owner's name lists carry the same tags. */
    private static final List<String> LANGUAGES = languages();

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private static List<String> languages() {
        List<String> tags = new ArrayList<>(Languages.OFFICIAL);
        tags.add("hi-ZA");
        return List.copyOf(tags);
    }

    @Override
    public String id() {
        return "wikidata";
    }

    @Override
    public List<String> pins() {
        return List.of(PIN);
    }

    @Override
    public Derived derive(Inputs inputs) throws IOException {
        Pin pin = inputs.pin(PIN);
        JsonNode answer;
        try (InputStream in = Files.newInputStream(inputs.file(PIN))) {
            answer = JSON.readTree(in);
        }
        List<String> given = new ArrayList<>();
        List<String> family = new ArrayList<>();
        for (JsonNode binding : answer.path("results").path("bindings")) {
            String name = binding.path("name").path("value").asString("");
            switch (binding.path("kind").path("value").asString("")) {
                case "given" -> TokenExtractor.tokens(name, given::add);
                case "family" -> TokenExtractor.tokens(name, family::add);
                default -> throw new IOException("wikidata answer: kind must be given or family");
            }
        }
        List<String> notes = VocabularySource.provenance("import-wikidata.sh", pin);
        String licence = "CC0 1.0, https://creativecommons.org/publicdomain/zero/1.0/ (Wikidata)";
        return new Derived(List.of(
                new VocabularyFile(
                        FIRST_NAMES,
                        VocabularyKind.NAME,
                        LANGUAGES,
                        source("given names (P735)", pin),
                        licence,
                        notes,
                        given),
                new VocabularyFile(
                        SURNAMES,
                        VocabularyKind.NAME,
                        LANGUAGES,
                        source("family names (P734)", pin),
                        licence,
                        notes,
                        family)));
    }

    private static String source(String what, Pin pin) {
        return "Wikidata " + what + " of people with South African citizenship (P27 Q258), native label (P1705);"
                + " query scripts/vocab/wikidata-names.rq, answered " + pin.retrieved();
    }
}
