package za.co.screenwise.core.vocabimport;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.net.URI;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;

class PinsTest {

    private static final String SHA_A = "a".repeat(64);
    private static final String SHA_B = "b".repeat(64);

    private static final String TEXT = "# comment kept\n"
            + "one\thttps://example.org/one.zip\t" + SHA_A + "\t2026-09-30\n"
            + "\n"
            + "two\thttps://example.org/two.tar.gz\t" + SHA_B + "\t2026-09-29\n";

    @Test
    void readsOneRowPerDownload() {
        Pins pins = Pins.parse(TEXT);

        assertThat(pins.get("one"))
                .isEqualTo(new Pin("one", URI.create("https://example.org/one.zip"), SHA_A, LocalDate.of(2026, 9, 30)));
        assertThat(pins.ids()).containsExactly("one", "two");
    }

    @Test
    void replacingARowKeepsEveryOtherLineAsItWas() {
        Pin refreshed = new Pin("two", URI.create("https://example.org/two.tar.gz"), SHA_A, LocalDate.of(2026, 10, 1));

        assertThat(Pins.parse(TEXT).with(refreshed).render())
                .isEqualTo(TEXT.replace(SHA_B + "\t2026-09-29", SHA_A + "\t2026-10-01"));
    }

    @Test
    void refusesAnUnknownId() {
        assertThatThrownBy(() -> Pins.parse(TEXT).get("three"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("three");
    }

    @Test
    void refusesMalformedRowsByLine() {
        assertThatThrownBy(() -> Pins.parse("one\thttps://example.org\tnot-a-hash\t2026-09-30\n"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("line 1");
        assertThatThrownBy(() -> Pins.parse("one\thttps://example.org\n"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("line 1");
        assertThatThrownBy(() -> Pins.parse("one\thttps://example.org/a\t" + SHA_A + "\t2026-09-30\n"
                        + "one\thttps://example.org/b\t" + SHA_A + "\t2026-09-30\n"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("line 2");
    }

    @Test
    void refusesAPlainHttpUrl() {
        assertThatThrownBy(() -> new Pin("one", URI.create("http://example.org/a"), SHA_A, LocalDate.of(2026, 9, 30)))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
