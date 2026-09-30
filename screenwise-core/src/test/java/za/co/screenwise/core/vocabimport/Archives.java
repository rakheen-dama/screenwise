package za.co.screenwise.core.vocabimport;

import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.Predicate;
import java.util.zip.GZIPInputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/** Reads one member of a downloaded archive (zip, or tar compressed with gzip) without unpacking it. */
final class Archives {

    /** Reads a member. */
    @FunctionalInterface
    interface MemberReader {
        void read(InputStream member) throws IOException;
    }

    private static final int BLOCK = 512;

    private Archives() {}

    /**
     * Reads the one zip member whose name {@code wanted} accepts.
     *
     * @throws IOException if none or more than one member matches
     */
    static void zipMember(Path zip, Predicate<String> wanted, MemberReader reader) throws IOException {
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
            try (InputStream in = file.getInputStream(found)) {
                reader.read(in);
            }
        }
    }

    /**
     * Reads the first regular member of a {@code .tar.gz} whose name {@code wanted} accepts. Only
     * ustar and plain tar headers are read; the importers need nothing else.
     *
     * @throws IOException if no member matches or the archive is cut short
     */
    static void tarGzMember(Path tarGz, Predicate<String> wanted, MemberReader reader) throws IOException {
        try (InputStream in = new GZIPInputStream(Files.newInputStream(tarGz), 1 << 16)) {
            byte[] header = new byte[BLOCK];
            while (readBlock(in, header)) {
                if (isZeroBlock(header)) {
                    break;
                }
                String name = text(header, 345, 155).isEmpty()
                        ? text(header, 0, 100)
                        : text(header, 345, 155) + "/" + text(header, 0, 100);
                String octalSize = text(header, 124, 12).strip();
                long size = octalSize.isEmpty() ? 0 : Long.parseLong(octalSize, 8);
                byte type = header[156];
                boolean regular = type == '0' || type == 0;
                if (regular && wanted.test(name)) {
                    reader.read(new BoundedInputStream(in, size));
                    return;
                }
                skip(in, (size + BLOCK - 1) / BLOCK * BLOCK);
            }
        }
        throw new IOException(tarGz.getFileName() + ": no member matches");
    }

    private static boolean readBlock(InputStream in, byte[] block) throws IOException {
        int read = in.readNBytes(block, 0, BLOCK);
        if (read == 0) {
            return false;
        }
        if (read < BLOCK) {
            throw new EOFException("tar archive cut short");
        }
        return true;
    }

    private static boolean isZeroBlock(byte[] block) {
        for (byte b : block) {
            if (b != 0) {
                return false;
            }
        }
        return true;
    }

    private static String text(byte[] header, int offset, int length) {
        int end = offset;
        while (end < offset + length && header[end] != 0) {
            end++;
        }
        return new String(header, offset, end - offset, StandardCharsets.UTF_8);
    }

    private static void skip(InputStream in, long bytes) throws IOException {
        long left = bytes;
        while (left > 0) {
            long skipped = in.skip(left);
            if (skipped <= 0) {
                if (in.read() < 0) {
                    throw new EOFException("tar archive cut short");
                }
                skipped = 1;
            }
            left -= skipped;
        }
    }

    /** The member's bytes only; closing it leaves the archive stream open. */
    private static final class BoundedInputStream extends InputStream {

        private final InputStream in;
        private long left;

        BoundedInputStream(InputStream in, long size) {
            this.in = in;
            this.left = size;
        }

        @Override
        public int read() throws IOException {
            if (left <= 0) {
                return -1;
            }
            int b = in.read();
            if (b < 0) {
                throw new EOFException("tar member cut short");
            }
            left--;
            return b;
        }

        @Override
        public int read(byte[] buffer, int offset, int length) throws IOException {
            if (left <= 0) {
                return -1;
            }
            int read = in.read(buffer, offset, (int) Math.min(length, left));
            if (read < 0) {
                throw new EOFException("tar member cut short");
            }
            left -= read;
            return read;
        }
    }
}
