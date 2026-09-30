package za.co.screenwise.core.vocabimport;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.Charset;

/** Reads a member line by line; malformed bytes become U+FFFD, which no token keeps. */
final class Lines {

    /** Receives one line. */
    @FunctionalInterface
    interface LineConsumer {
        void line(String line) throws IOException;
    }

    private Lines() {}

    static void forEach(InputStream in, Charset charset, LineConsumer consumer) throws IOException {
        BufferedReader reader = new BufferedReader(new InputStreamReader(in, charset), 1 << 16);
        boolean first = true;
        for (String line = reader.readLine(); line != null; line = reader.readLine()) {
            if (first && line.startsWith("\uFEFF")) {
                line = line.substring(1);
            }
            first = false;
            consumer.line(line);
        }
    }
}
