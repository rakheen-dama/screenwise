package za.co.screenwise.core.archfixture;

import java.io.FileReader;
import java.io.IOException;

/** Breaks the no-file-system rule on purpose, through java.io rather than java.nio. */
public final class UsesFileReader {

    private UsesFileReader() {}

    public static int firstChar(String name) throws IOException {
        try (FileReader reader = new FileReader(name, java.nio.charset.StandardCharsets.UTF_8)) {
            return reader.read();
        }
    }
}
