package za.co.screenwise.core.vocabimport;

import java.net.URI;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * {@code scripts/vocab/pins.tsv}: one tab-separated row per download ({@code id, url, sha256,
 * retrieved}), with comment and blank lines kept as they are, so that re-pinning one download
 * changes one line.
 */
final class Pins {

    private final List<String> lines;
    private final Map<String, Pin> pins;

    private Pins(List<String> lines, Map<String, Pin> pins) {
        this.lines = List.copyOf(lines);
        this.pins = pins;
    }

    static Pins parse(String text) {
        List<String> lines = text.lines().toList();
        Map<String, Pin> pins = new LinkedHashMap<>();
        for (int i = 0; i < lines.size(); i++) {
            String line = lines.get(i);
            if (line.isBlank() || line.startsWith("#")) {
                continue;
            }
            Pin pin = row(line, i + 1);
            if (pins.putIfAbsent(pin.id(), pin) != null) {
                throw new IllegalArgumentException("pins line " + (i + 1) + ": id " + pin.id() + " appears twice");
            }
        }
        return new Pins(lines, pins);
    }

    private static Pin row(String line, int number) {
        String[] fields = line.split("\t", -1);
        if (fields.length != 4) {
            throw new IllegalArgumentException("pins line " + number + ": expected id, url, sha256, retrieved");
        }
        try {
            return new Pin(fields[0], URI.create(fields[1]), fields[2], LocalDate.parse(fields[3]));
        } catch (IllegalArgumentException | DateTimeParseException e) {
            throw new IllegalArgumentException("pins line " + number + ": " + e.getMessage(), e);
        }
    }

    /** Ids in file order. */
    List<String> ids() {
        return List.copyOf(pins.keySet());
    }

    /** @throws IllegalArgumentException if no row has this id */
    Pin get(String id) {
        Pin pin = pins.get(id);
        if (pin == null) {
            throw new IllegalArgumentException("no pin " + id + " in scripts/vocab/pins.tsv");
        }
        return pin;
    }

    /** These pins with the row of {@code pin.id()} replaced. */
    Pins with(Pin pin) {
        get(pin.id());
        List<String> replaced = new ArrayList<>();
        for (String line : lines) {
            boolean row = !line.isBlank() && !line.startsWith("#");
            replaced.add(row && line.startsWith(pin.id() + "\t") ? render(pin) : line);
        }
        Map<String, Pin> updated = new LinkedHashMap<>(pins);
        updated.put(pin.id(), pin);
        return new Pins(replaced, updated);
    }

    private static String render(Pin pin) {
        return pin.id() + "\t" + pin.url() + "\t" + pin.sha256() + "\t" + pin.retrieved();
    }

    /** The file's text, each line ending in a line feed. */
    String render() {
        StringBuilder text = new StringBuilder();
        lines.forEach(line -> text.append(line).append('\n'));
        return text.toString();
    }
}
