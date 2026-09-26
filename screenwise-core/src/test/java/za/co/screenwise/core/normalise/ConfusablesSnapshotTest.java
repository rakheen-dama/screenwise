package za.co.screenwise.core.normalise;

import static org.assertj.core.api.Assertions.assertThat;

import com.ibm.icu.lang.UCharacter;
import com.ibm.icu.lang.UProperty;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Pins what ICU's data folds today, so that an ICU upgrade shows exactly which code points change:
 * every fold changes {@code normalised_text}, the cache key and lexicon indexing (ADR 0009). When
 * the snapshot differs, the test writes the current map to {@code target/confusable-folds.txt};
 * review the diff against {@code src/test/resources/normalise/confusable-folds.txt}, then copy it
 * over.
 */
class ConfusablesSnapshotTest {

    private static final String SNAPSHOT = "/normalise/confusable-folds.txt";

    /** Default-ignorable code points in ICU's Unicode 16 data; a change here changes what is stripped. */
    private static final int DEFAULT_IGNORABLE_COUNT = 4174;

    @Test
    void theFoldMapMatchesTheCommittedSnapshot() throws IOException {
        List<String> actual = foldMap();
        List<String> expected = snapshot();

        if (!actual.equals(expected)) {
            Path out = Path.of("target", "confusable-folds.txt");
            Files.createDirectories(out.getParent());
            Files.write(out, actual, StandardCharsets.UTF_8);
        }
        assertThat(actual)
                .as("fold map (current map written to target/confusable-folds.txt)")
                .containsExactlyElementsOf(expected);
    }

    @Test
    void theDefaultIgnorableSetHasTheExpectedSize() {
        int count = 0;
        for (int codePoint = 0x80; codePoint <= 0x10FFFF; codePoint++) {
            if (UCharacter.hasBinaryProperty(codePoint, UProperty.DEFAULT_IGNORABLE_CODE_POINT)) {
                count++;
            }
        }
        assertThat(count).as("default-ignorable code points").isEqualTo(DEFAULT_IGNORABLE_COUNT);
    }

    private static List<String> foldMap() {
        List<String> lines = new ArrayList<>();
        for (int codePoint = 0x80; codePoint <= 0x10FFFF; codePoint++) {
            String letters = Confusables.asciiLetters(codePoint);
            if (letters != null) {
                lines.add(String.format("U+%04X %s", codePoint, letters));
            }
        }
        return lines;
    }

    private static List<String> snapshot() {
        try (InputStream in = ConfusablesSnapshotTest.class.getResourceAsStream(SNAPSHOT)) {
            if (in == null) {
                return List.of();
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8).lines().toList();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
