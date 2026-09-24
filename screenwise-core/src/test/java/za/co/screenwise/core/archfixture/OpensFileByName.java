package za.co.screenwise.core.archfixture;

import java.io.IOException;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;

/** Opens a file through a constructor that takes a file name, which depends on no File or Path type. */
public final class OpensFileByName {

    private OpensFileByName() {}

    public static void write(String name) throws IOException {
        try (PrintWriter out = new PrintWriter(name, StandardCharsets.UTF_8)) {
            out.print("x");
        }
    }
}
