package za.co.screenwise.app.platform;

import com.fasterxml.jackson.annotation.JsonCreator;
import java.util.Objects;
import org.jspecify.annotations.Nullable;
import tools.jackson.core.JsonGenerator;
import tools.jackson.databind.DatabindException;
import tools.jackson.databind.SerializationContext;
import tools.jackson.databind.ValueSerializer;
import tools.jackson.databind.annotation.JsonSerialize;

/**
 * Screened text, wrapped so that it cannot reach a log line, an exception message or a response by
 * accident. {@link #toString()} prints only the length, so a record holding one prints safely. It
 * reads from a JSON string, but refuses to be written as JSON: responses carry reason codes, never
 * the text (docs/standards/security.md). Call {@link #reveal()} only where the text is the work: the
 * engine, the decision row, the deep-review provider.
 */
@JsonSerialize(using = Redacted.Refuse.class)
public final class Redacted {

    private final String text;

    private Redacted(String text) {
        this.text = text;
    }

    /** Wraps {@code text}. */
    @JsonCreator(mode = JsonCreator.Mode.DELEGATING)
    public static Redacted of(String text) {
        return new Redacted(Objects.requireNonNull(text, "text"));
    }

    /** The text itself. Never log or return what this gives you. */
    public String reveal() {
        return text;
    }

    @Override
    public boolean equals(@Nullable Object other) {
        return other instanceof Redacted redacted && text.equals(redacted.text);
    }

    @Override
    public int hashCode() {
        return text.hashCode();
    }

    @Override
    public String toString() {
        return "<redacted: " + text.codePointCount(0, text.length()) + " code points>";
    }

    /** Fails any attempt to write screened text as JSON, without quoting it. */
    static final class Refuse extends ValueSerializer<Redacted> {
        @Override
        public void serialize(Redacted value, JsonGenerator generator, SerializationContext context) {
            throw DatabindException.from(generator, "screened text is never written as JSON");
        }
    }
}
