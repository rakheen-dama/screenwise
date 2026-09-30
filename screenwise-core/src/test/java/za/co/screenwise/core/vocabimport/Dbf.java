package za.co.screenwise.core.vocabimport;

import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.function.Consumer;

/**
 * Reads one character field of a dBase table, the attribute part of a shapefile. Geofabrik's
 * extracts declare UTF-8 (their {@code .cpg} files); a value cut inside a character decodes to
 * U+FFFD, which no token keeps. Deleted records are skipped.
 */
final class Dbf {

    private static final int FIELD_DESCRIPTOR = 32;
    private static final byte DESCRIPTORS_END = 0x0D;

    private Dbf() {}

    /**
     * Reports the value of {@code field} in every record, trailing blanks removed; empty values are
     * not reported.
     *
     * @throws IOException if the table has no such field or is cut short
     */
    static void values(InputStream in, String field, Consumer<String> sink) throws IOException {
        ByteBuffer header = ByteBuffer.wrap(read(in, 32)).order(ByteOrder.LITTLE_ENDIAN);
        int records = header.getInt(4);
        int headerLength = Short.toUnsignedInt(header.getShort(8));
        int recordLength = Short.toUnsignedInt(header.getShort(10));
        byte[] descriptors = read(in, headerLength - 32);
        int offset = 1; // the deletion flag comes first in every record
        int start = -1;
        int length = 0;
        for (int at = 0;
                at + FIELD_DESCRIPTOR <= descriptors.length && descriptors[at] != DESCRIPTORS_END;
                at += FIELD_DESCRIPTOR) {
            int width = Byte.toUnsignedInt(descriptors[at + 16]);
            if (name(descriptors, at).equalsIgnoreCase(field)) {
                start = offset;
                length = width;
            }
            offset += width;
        }
        if (start < 0) {
            throw new IOException("dBase table has no field " + field);
        }
        for (int i = 0; i < records; i++) {
            byte[] record = read(in, recordLength);
            if (record[0] == '*') {
                continue;
            }
            String value = new String(record, start, length, StandardCharsets.UTF_8).strip();
            if (!value.isEmpty()) {
                sink.accept(value);
            }
        }
    }

    private static String name(byte[] descriptors, int at) {
        int end = at;
        while (end < at + 11 && descriptors[end] != 0) {
            end++;
        }
        return new String(descriptors, at, end - at, StandardCharsets.US_ASCII);
    }

    private static byte[] read(InputStream in, int length) throws IOException {
        if (length < 0) {
            throw new IOException("dBase header is malformed");
        }
        byte[] bytes = in.readNBytes(length);
        if (bytes.length < length) {
            throw new EOFException("dBase table cut short");
        }
        return bytes;
    }
}
