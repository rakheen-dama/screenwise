package za.co.screenwise.core.archfixture;

import java.io.IOException;
import java.util.zip.ZipFile;

/** Opens an archive by file name, which the no-file-system rule must also catch. */
public final class OpensZipByName {

    private OpensZipByName() {}

    public static int entries(String name) throws IOException {
        try (ZipFile zip = new ZipFile(name)) {
            return zip.size();
        }
    }
}
