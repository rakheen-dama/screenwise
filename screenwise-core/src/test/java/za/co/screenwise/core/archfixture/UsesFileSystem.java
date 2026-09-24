package za.co.screenwise.core.archfixture;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/** Breaks the no-file-system rule on purpose. */
public final class UsesFileSystem {

    private UsesFileSystem() {}

    public static String read(Path path) throws IOException {
        return Files.readString(path);
    }
}
