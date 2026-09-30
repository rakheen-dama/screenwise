package za.co.screenwise.core.vocabimport;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.Predicate;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/** Reads one member of a downloaded zip archive without unpacking it, and caps what is read. */
final class Archives {

    /** Reads a member. */
    @FunctionalInterface
    interface MemberReader {
        void read(InputStream member) throws IOException;
    }

    /**
     * The most a streamed member may hold. The largest pinned one (an OSM road table) is well under
     * 1 GiB; this stops a malformed or hostile archive from feeding the importer without end.
     */
    static final long MAX_MEMBER_BYTES = 4L << 30;

    /** The most a file or member read whole into memory may hold (a dictionary, a licence, an answer). */
    static final int MAX_IN_MEMORY_BYTES = 64 << 20;

    private Archives() {}

    /**
     * All of {@code in}, refusing more than {@code limit} bytes rather than running out of memory.
     *
     * @throws IOException if there is more
     */
    static byte[] readAll(InputStream in, int limit) throws IOException {
        byte[] bytes = in.readNBytes(limit + 1);
        if (bytes.length > limit) {
            throw new IOException("more than " + limit + " bytes; refused");
        }
        return bytes;
    }

    /**
     * A whole file, refusing one larger than {@link #MAX_IN_MEMORY_BYTES}.
     *
     * @throws IOException if it is larger
     */
    static byte[] readAll(Path file) throws IOException {
        if (Files.size(file) > MAX_IN_MEMORY_BYTES) {
            throw new IOException(file.getFileName() + ": more than " + MAX_IN_MEMORY_BYTES + " bytes; refused");
        }
        return Files.readAllBytes(file);
    }

    /**
     * Reads the one zip member whose name {@code wanted} accepts.
     *
     * @throws IOException if none or more than one member matches
     */
    static void zipMember(Path zip, Predicate<String> wanted, MemberReader reader) throws IOException {
        zipMember(zip, wanted, MAX_MEMBER_BYTES, reader);
    }

    /**
     * As {@link #zipMember(Path, Predicate, MemberReader)}, refusing a member of more than
     * {@code limit} bytes, whatever size its entry declares.
     */
    static void zipMember(Path zip, Predicate<String> wanted, long limit, MemberReader reader) throws IOException {
        // Names without the UTF-8 flag are in the zip's legacy code page; some corpora have such names, and
        // the members we want are ASCII, so reading them as ISO 8859-1 never fails and never misreads one.
        try (ZipFile file = new ZipFile(zip.toFile(), StandardCharsets.ISO_8859_1)) {
            ZipEntry found = null;
            for (ZipEntry entry : file.stream().toList()) {
                if (!entry.isDirectory() && wanted.test(entry.getName())) {
                    if (found != null) {
                        throw new IOException(zip.getFileName() + ": more than one member matches");
                    }
                    found = entry;
                }
            }
            if (found == null) {
                throw new IOException(zip.getFileName() + ": no member matches");
            }
            if (found.getSize() > limit) {
                throw new IOException(zip.getFileName() + ": member larger than " + limit + " bytes; refused");
            }
            try (InputStream in = new BoundedInputStream(file.getInputStream(found), limit)) {
                reader.read(in);
            }
        }
    }

    /** A zip member's bytes, refusing to read past {@code limit} whatever size the entry declares. */
    private static final class BoundedInputStream extends InputStream {

        private final InputStream in;
        private final long limit;
        private long left;

        BoundedInputStream(InputStream in, long limit) {
            this.in = in;
            this.limit = limit;
            this.left = limit;
        }

        @Override
        public int read() throws IOException {
            byte[] one = new byte[1];
            int read = read(one, 0, 1);
            return read < 0 ? -1 : one[0] & 0xff;
        }

        @Override
        public int read(byte[] buffer, int offset, int length) throws IOException {
            if (left <= 0) {
                if (in.read() >= 0) {
                    throw new IOException("member larger than " + limit + " bytes; refused");
                }
                return -1;
            }
            int read = in.read(buffer, offset, (int) Math.min(length, left));
            if (read > 0) {
                left -= read;
            }
            return read;
        }

        @Override
        public void close() throws IOException {
            in.close();
        }
    }
}
