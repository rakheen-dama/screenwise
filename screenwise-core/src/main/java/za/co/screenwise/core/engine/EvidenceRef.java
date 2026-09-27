package za.co.screenwise.core.engine;

import java.util.Objects;
import java.util.Optional;

/**
 * Points at what produced a {@link Signal}: a lexicon entry id, a restricted-name id or a model
 * version, and for a match the span of the original text it covers. It never holds the matched
 * text. Full evidence is for the admin console only; API responses carry reason codes instead
 * (docs/design/03-api.md).
 *
 * <p>{@code span} is an {@link Optional} component (the coding standard's record exception): a
 * model score or a past decision covers no span. Use the one-argument constructor then.
 *
 * @param id opaque identifier, never blank
 * @param span where in the original text the evidence lies, if it lies anywhere
 */
public record EvidenceRef(String id, Optional<Span> span) {

    /**
     * A range of original code points, end exclusive. The code points, not the text: a span says
     * where, never what.
     *
     * @param start first original code point, from 0
     * @param end original code point just past the last one, above {@code start}
     */
    public record Span(int start, int end) {

        /** @throws IllegalArgumentException if {@code start} is negative or the span is empty */
        public Span {
            if (start < 0 || end <= start) {
                throw new IllegalArgumentException("span must satisfy 0 <= start < end");
            }
        }
    }

    public EvidenceRef {
        Checks.nonBlank(id, "id");
        Objects.requireNonNull(span, "span");
    }

    /** Evidence with no span. */
    public EvidenceRef(String id) {
        this(id, Optional.empty());
    }

    /** Evidence covering original code points {@code [start, end)}. */
    public EvidenceRef(String id, int start, int end) {
        this(id, Optional.of(new Span(start, end)));
    }
}
