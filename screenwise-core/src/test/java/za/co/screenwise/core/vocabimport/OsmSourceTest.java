package za.co.screenwise.core.vocabimport;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayInputStream;
import java.io.EOFException;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class OsmSourceTest {

    private static List<String> names(String sample) {
        return Samples.text("osm/" + sample).lines().toList();
    }

    @Test
    void importsTheNamesOfTheSampleLayersToTheExpectedBytesEveryTime(@TempDir Path work) throws IOException {
        Map<String, byte[]> members = new TreeMap<>();
        for (String layer : OsmSource.LAYERS) {
            members.put("gis_osm_" + layer + "_free_1.dbf", Samples.dbf(List.of()));
        }
        members.put("gis_osm_places_free_1.dbf", Samples.dbf(names("places.txt")));
        members.put("gis_osm_roads_free_1.dbf", Samples.dbf(names("roads.txt")));
        members.put("gis_osm_pofw_a_free_1.dbf", Samples.dbf(names("pofw.txt")));
        // A layer the source leaves out: its names must not appear.
        members.put("gis_osm_buildings_a_free_1.dbf", Samples.dbf(List.of("Buildingonly House")));
        Path zip = Samples.zip(work.resolve("south-africa-260101-free.shp.zip"), members);
        VocabularySource.Inputs inputs = new VocabularySource.Inputs(
                Map.of(OsmSource.PIN, Samples.pin(OsmSource.PIN, "south-africa-260101-free.shp.zip")),
                Map.of(OsmSource.PIN, zip));

        List<Map<String, byte[]>> runs = Samples.importTwice(new OsmSource(), inputs, work);

        assertThat(runs.get(0)).containsOnlyKeys(OsmSource.FILE);
        assertThat(new String(runs.get(0).get(OsmSource.FILE), StandardCharsets.UTF_8))
                .isEqualTo(Samples.text("osm/" + OsmSource.FILE));
        assertThat(runs.get(1).get(OsmSource.FILE)).isEqualTo(runs.get(0).get(OsmSource.FILE));
    }

    @Test
    void readsOneFieldOfEveryRecordThatIsNotDeleted() throws IOException {
        List<String> values = new ArrayList<>();

        Dbf.values(
                new ByteArrayInputStream(Samples.dbf(List.of("Riverbank", "*Gone", "", "Tšhwane"))),
                "NAME",
                values::add);

        assertThat(values).containsExactly("Riverbank", "Tšhwane");
    }

    @Test
    void refusesATableWithoutTheField() {
        assertThatThrownBy(() -> Dbf.values(new ByteArrayInputStream(Samples.dbf(List.of("x"))), "alt_name", v -> {}))
                .isInstanceOf(IOException.class)
                .hasMessageContaining("alt_name");
    }

    @Test
    void refusesATableCutShort() {
        byte[] table = Samples.dbf(List.of("Riverbank", "Stokvel"));

        assertThatThrownBy(() ->
                        Dbf.values(new ByteArrayInputStream(Arrays.copyOf(table, table.length - 60)), "name", v -> {}))
                .isInstanceOf(EOFException.class);
    }
}
