package za.co.screenwise.core.vocabimport;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.net.URI;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.zip.GZIPOutputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import za.co.screenwise.core.testsupport.DataDirectory;

/**
 * The checked-in samples under {@code src/test/resources/vocabimport/}, and archives built from
 * them the way the real downloads are packed. Archives carry fixed timestamps, so the same sample
 * always gives the same bytes.
 */
final class Samples {

    static final LocalDate RETRIEVED = LocalDate.of(2026, 9, 30);

    private Samples() {}

    static byte[] resource(String name) {
        try (InputStream in = Samples.class.getResourceAsStream("/vocabimport/" + name)) {
            if (in == null) {
                throw new IllegalArgumentException("no sample " + name);
            }
            return in.readAllBytes();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    static String text(String name) {
        return new String(resource(name), StandardCharsets.UTF_8);
    }

    /**
     * A pin for a sample input. Its hash is the id's, not the archive's: an archive built by these tests may
     * compress differently on another JDK, and only the fetcher checks hashes.
     */
    static Pin pin(String id) {
        return new Pin(
                id,
                URI.create("https://example.org/" + id),
                Fetcher.sha256(id.getBytes(StandardCharsets.UTF_8)),
                RETRIEVED);
    }

    /** A pin whose URL ends in {@code fileName}, for sources that tell packages from plain files by it. */
    static Pin pin(String id, String fileName) {
        Pin pin = pin(id);
        return new Pin(id, URI.create(pin.url() + "/" + fileName), pin.sha256(), pin.retrieved());
    }

    /** One input pinned as {@code id}. */
    static VocabularySource.Inputs inputs(String id, Path file) {
        return new VocabularySource.Inputs(Map.of(id, pin(id)), Map.of(id, file));
    }

    /** The synthetic lexicon of {@code data/examples}, which the samples collide with on purpose. */
    static LexiconCollisions syntheticLexicon() throws IOException {
        return LexiconCollisions.of(Map.of(
                "examples/lexicon-synthetic.csv",
                Files.readString(
                        DataDirectory.find().resolve("examples/lexicon-synthetic.csv"), StandardCharsets.UTF_8)));
    }

    /**
     * Imports twice into fresh directories and returns both results, for the byte-identity check.
     */
    static List<Map<String, byte[]>> importTwice(VocabularySource source, VocabularySource.Inputs inputs, Path work)
            throws IOException {
        List<Map<String, byte[]>> runs = new ArrayList<>();
        for (String run : List.of("first", "second")) {
            Path out = work.resolve(run);
            VocabularyImport.run(source, inputs, syntheticLexicon(), out);
            runs.add(files(out));
        }
        return runs;
    }

    static Path zip(Path target, Map<String, byte[]> members) throws IOException {
        try (ZipOutputStream out = new ZipOutputStream(Files.newOutputStream(target))) {
            for (Map.Entry<String, byte[]> member : new TreeMap<>(members).entrySet()) {
                ZipEntry entry = new ZipEntry(member.getKey());
                entry.setTime(0);
                out.putNextEntry(entry);
                out.write(member.getValue());
                out.closeEntry();
            }
        }
        return target;
    }

    static Path tarGz(Path target, Map<String, byte[]> members) throws IOException {
        try (OutputStream out = new GZIPOutputStream(Files.newOutputStream(target))) {
            for (Map.Entry<String, byte[]> member : new TreeMap<>(members).entrySet()) {
                out.write(tarHeader(member.getKey(), member.getValue().length));
                out.write(member.getValue());
                out.write(new byte[(512 - member.getValue().length % 512) % 512]);
            }
            out.write(new byte[1024]);
        }
        return target;
    }

    /** A ustar header: the name, a size in octal and a checksum, the rest zero. */
    private static byte[] tarHeader(String name, int size) {
        byte[] header = new byte[512];
        byte[] nameBytes = name.getBytes(StandardCharsets.UTF_8);
        System.arraycopy(nameBytes, 0, header, 0, nameBytes.length);
        put(header, 100, "0000644");
        put(header, 124, String.format("%011o", size));
        put(header, 136, "00000000000");
        header[156] = '0';
        put(header, 257, "ustar");
        put(header, 263, "00");
        Arrays.fill(header, 148, 156, (byte) ' ');
        int checksum = 0;
        for (byte b : header) {
            checksum += b & 0xff;
        }
        put(header, 148, String.format("%06o", checksum));
        header[154] = 0;
        return header;
    }

    private static void put(byte[] header, int offset, String value) {
        byte[] bytes = value.getBytes(StandardCharsets.US_ASCII);
        System.arraycopy(bytes, 0, header, offset, bytes.length);
    }

    /**
     * A dBase table as Geofabrik writes one (osm_id, code, fclass, name), with one record per name.
     * A name starting with {@code *} becomes a deleted record, without the star.
     */
    static byte[] dbf(List<String> names) {
        String[][] fields = {{"osm_id", "10"}, {"code", "4"}, {"fclass", "28"}, {"name", "100"}};
        int recordLength = 1 + 10 + 4 + 28 + 100;
        int headerLength = 32 + 32 * fields.length + 1;
        ByteBuffer out = ByteBuffer.allocate(headerLength + recordLength * names.size() + 1)
                .order(ByteOrder.LITTLE_ENDIAN);
        out.put((byte) 0x03).put(new byte[] {126, 1, 1});
        out.putInt(names.size()).putShort((short) headerLength).putShort((short) recordLength);
        out.put(new byte[20]);
        for (String[] field : fields) {
            byte[] descriptor = new byte[32];
            byte[] name = field[0].getBytes(StandardCharsets.US_ASCII);
            System.arraycopy(name, 0, descriptor, 0, name.length);
            descriptor[11] = 'C';
            descriptor[16] = (byte) Integer.parseInt(field[1]);
            out.put(descriptor);
        }
        out.put((byte) 0x0D);
        for (int i = 0; i < names.size(); i++) {
            boolean deleted = names.get(i).startsWith("*");
            out.put((byte) (deleted ? '*' : ' '));
            out.put(padded(String.valueOf(1000 + i), 10));
            out.put(padded("1001", 4));
            out.put(padded("city", 28));
            out.put(padded(deleted ? names.get(i).substring(1) : names.get(i), 100));
        }
        out.put((byte) 0x1A);
        return out.array();
    }

    private static byte[] padded(String value, int width) {
        byte[] field = new byte[width];
        Arrays.fill(field, (byte) ' ');
        byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
        System.arraycopy(bytes, 0, field, 0, Math.min(bytes.length, width));
        return field;
    }

    /** A directory's files as text, by name, for byte-identity checks. */
    static Map<String, byte[]> files(Path directory) throws IOException {
        Map<String, byte[]> files = new TreeMap<>();
        try (var listed = Files.list(directory)) {
            for (Path file : listed.toList()) {
                files.put(file.getFileName().toString(), Files.readAllBytes(file));
            }
        }
        return files;
    }

    static byte[] concat(byte[]... parts) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        for (byte[] part : parts) {
            out.writeBytes(part);
        }
        return out.toByteArray();
    }
}
