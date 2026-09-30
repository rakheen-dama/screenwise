package za.co.screenwise.core.vocabimport;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class FetcherTest {

    private static final URI URL = URI.create("https://example.org/sample.zip");
    private static final LocalDate DAY = LocalDate.of(2026, 9, 30);

    @TempDir
    Path cache;

    private final List<URI> downloads = new ArrayList<>();
    private byte[] served = "pinned bytes".getBytes(StandardCharsets.UTF_8);

    private Fetcher fetcher() {
        return new Fetcher(cache, (url, target) -> {
            downloads.add(url);
            Files.write(target, served);
        });
    }

    private Pin pin(byte[] bytes) {
        return new Pin("sample", URL, Fetcher.sha256(bytes), DAY);
    }

    @Test
    void downloadsOnceAndThenServesTheCachedFile() throws IOException {
        Pin pin = pin(served);

        Path first = fetcher().fetch(pin);
        Path second = fetcher().fetch(pin);

        assertThat(first).isEqualTo(second);
        assertThat(Files.readAllBytes(first)).isEqualTo(served);
        assertThat(downloads).containsExactly(URL);
    }

    @Test
    void refusesBytesThatDoNotMatchThePinAndKeepsNothing() throws IOException {
        Pin pin = pin("other bytes".getBytes(StandardCharsets.UTF_8));

        assertThatThrownBy(() -> fetcher().fetch(pin))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("sample")
                .hasMessageContaining("--refresh");
        try (var left = Files.walk(cache)) {
            assertThat(left.filter(Files::isRegularFile)).isEmpty();
        }
    }

    @Test
    void refusesACachedFileThatWasChangedSinceAndFetchesAgain() throws IOException {
        Pin pin = pin(served);
        Path cached = fetcher().fetch(pin);
        Files.writeString(cached, "tampered");

        assertThat(Files.readAllBytes(fetcher().fetch(pin))).isEqualTo(served);
        assertThat(downloads).hasSize(2);
    }

    @Test
    void refreshingPinsWhateverIsServedNowWithTheDay() throws IOException {
        Pin old = pin("old bytes".getBytes(StandardCharsets.UTF_8));

        Pin refreshed = fetcher().refresh(old, DAY.plusDays(1));

        assertThat(refreshed).isEqualTo(new Pin("sample", URL, Fetcher.sha256(served), DAY.plusDays(1)));
        assertThat(Files.readAllBytes(fetcher().fetch(refreshed))).isEqualTo(served);
        assertThat(downloads).hasSize(1);
    }

    @Test
    void theUserAgentNamesTheProductAndOnlyTheContactGivenAtRunTime() {
        assertThat(Fetcher.userAgent(Optional.empty())).isEqualTo("ScreenwiseVocabularyImport/1.0");
        assertThat(Fetcher.userAgent(Optional.of("  "))).isEqualTo("ScreenwiseVocabularyImport/1.0");
        assertThat(Fetcher.userAgent(Optional.of("data-team@example.org")))
                .isEqualTo("ScreenwiseVocabularyImport/1.0 (data-team@example.org)");
        assertThatThrownBy(() -> Fetcher.userAgent(Optional.of("a\r\nX-Injected: 1")))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void hashesAsLowerCaseHex() {
        assertThat(Fetcher.sha256(new byte[0]))
                .isEqualTo("e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855");
    }
}
