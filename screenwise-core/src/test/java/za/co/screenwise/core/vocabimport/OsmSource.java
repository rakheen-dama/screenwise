package za.co.screenwise.core.vocabimport;

import java.io.IOException;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import za.co.screenwise.core.data.VocabularyKind;

/**
 * OpenStreetMap, South Africa extract (ODbL 1.0), as Geofabrik publishes it in shapefile form: the
 * {@code name} of every feature in the layers that name places, streets and landmarks. Buildings,
 * railways and traffic features are left out: their names are mostly house numbers, line codes and
 * signals. Geofabrik keeps each year's 1 January extract, so the pin stays downloadable.
 */
final class OsmSource implements VocabularySource {

    static final String PIN = "osm-za";
    static final String FILE = "places-za-osm.txt";

    /** Layer file names without {@code gis_osm_} and {@code _free_1.dbf}; {@code _a} ones are areas. */
    static final List<String> LAYERS = List.of(
            "places",
            "places_a",
            "pois",
            "pois_a",
            "pofw",
            "pofw_a",
            "roads",
            "transport",
            "transport_a",
            "water_a",
            "waterways",
            "natural",
            "natural_a",
            "landuse_a");

    @Override
    public String id() {
        return "osm";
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
        for (String layer : LAYERS) {
            String member = "gis_osm_" + layer + "_free_1.dbf";
            Archives.zipMember(
                    inputs.file(PIN),
                    name -> name.equals(member) || name.endsWith("/" + member),
                    in -> Dbf.values(in, "name", name -> TokenExtractor.tokens(name, tokens::add)));
        }
        return new Derived(List.of(new VocabularyFile(
                FILE,
                VocabularyKind.PLACE,
                Languages.OFFICIAL,
                "OpenStreetMap South Africa extract by Geofabrik (" + fileName(pin) + "), name of every feature in the "
                        + String.join(", ", LAYERS) + " layers",
                "ODbL 1.0, https://opendatacommons.org/licenses/odbl/1-0/; © OpenStreetMap contributors,"
                        + " https://www.openstreetmap.org/copyright",
                VocabularySource.provenance("import-osm.sh", pin),
                List.copyOf(tokens))));
    }

    private static String fileName(Pin pin) {
        String path = pin.url().getPath();
        return path.substring(path.lastIndexOf('/') + 1);
    }
}
