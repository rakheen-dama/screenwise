package za.co.screenwise.core.vocabimport;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import za.co.screenwise.core.data.VocabularyKind;

/**
 * GeoNames, South Africa extract ({@code ZA.zip}, CC BY 4.0): the name and ASCII name of every
 * feature (populated places, farms, rivers, mountains, parks and so on), not the alternate names,
 * which are mostly transliterations into other scripts and languages.
 */
final class GeoNamesSource implements VocabularySource {

    static final String PIN = "geonames-za";
    static final String FILE = "places-za-geonames.txt";

    /** Columns of the dump (download.geonames.org/export/dump/readme.txt). */
    private static final int NAME = 1;

    private static final int ASCII_NAME = 2;

    @Override
    public String id() {
        return "geonames";
    }

    @Override
    public List<String> pins() {
        return List.of(PIN);
    }

    @Override
    public Derived derive(Inputs inputs) throws IOException {
        Pin pin = inputs.pin(PIN);
        // A set: the same street and place names recur hundreds of thousands of times.
        Set<String> tokens = new HashSet<>();
        Archives.zipMember(inputs.file(PIN), "ZA.txt"::equals, member -> {
            Lines.forEach(member, StandardCharsets.UTF_8, line -> {
                String[] columns = line.split("\t", -1);
                if (columns.length > ASCII_NAME) {
                    TokenExtractor.tokens(columns[NAME], tokens::add);
                    TokenExtractor.tokens(columns[ASCII_NAME], tokens::add);
                }
            });
        });
        return new Derived(List.of(new VocabularyFile(
                FILE,
                VocabularyKind.PLACE,
                Languages.OFFICIAL,
                "GeoNames South Africa extract (ZA.zip, retrieved " + pin.retrieved()
                        + "), name and ASCII name of every feature",
                "CC BY 4.0, https://creativecommons.org/licenses/by/4.0/; credit GeoNames, https://www.geonames.org",
                VocabularySource.provenance("import-geonames.sh", pin),
                List.copyOf(tokens))));
    }
}
