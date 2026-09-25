package za.co.screenwise.app.security;

import java.util.Objects;

/**
 * The authenticated API client a request belongs to. It always comes from the caller's credentials,
 * never from the request body, and every tenant query takes it (docs/standards/security.md).
 *
 * @param value the configured client id, never blank
 */
public record ClientId(String value) {

    /** Request attribute under which {@link BearerTokenFilter} stores the caller's {@code ClientId}. */
    public static final String ATTRIBUTE = "za.co.screenwise.app.security.ClientId";

    public ClientId {
        Objects.requireNonNull(value, "value");
        if (value.isBlank()) {
            throw new IllegalArgumentException("client id must not be blank");
        }
    }
}
