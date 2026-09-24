package za.co.screenwise.core.testsupport;

import java.nio.file.Files;
import java.nio.file.Path;

/** Finds the repository's {@code data/} directory from wherever Surefire runs a module's tests. */
public final class DataDirectory {

    private DataDirectory() {}

    /**
     * Walks up from the working directory to the first {@code data/} that holds a README and an
     * {@code examples/} folder.
     *
     * @throws IllegalStateException if there is none, rather than letting a test pass on nothing
     */
    public static Path find() {
        for (Path dir = Path.of("").toAbsolutePath(); dir != null; dir = dir.getParent()) {
            Path candidate = dir.resolve("data");
            if (Files.isRegularFile(candidate.resolve("README.md"))
                    && Files.isDirectory(candidate.resolve("examples"))) {
                return candidate;
            }
        }
        throw new IllegalStateException(
                "no data/ directory above " + Path.of("").toAbsolutePath());
    }
}
