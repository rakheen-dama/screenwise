package za.co.screenwise.app.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Authenticates {@code /v1} calls by a static bearer token and stores the caller's {@link ClientId}
 * as a request attribute. Anything else gets 401 with a problem-details body and a {@code
 * WWW-Authenticate: Bearer} header, before any controller runs.
 *
 * <p>Tokens are compared as SHA-256 digests with {@link MessageDigest#isEqual}, against every
 * configured client, so the time taken says nothing about how much of a token matched.
 */
// SKELETON: completed by T-036 (Spring Security resource server with JWTs)
final class BearerTokenFilter extends OncePerRequestFilter {

    private static final String PREFIX = "bearer ";
    private static final String UNAUTHORIZED = """
            {"type":"about:blank","title":"Unauthorized","status":401,\
            "detail":"A valid bearer token is required."}""";

    private final List<KnownClient> clients;

    BearerTokenFilter(ApiClientProperties properties) {
        this.clients = properties.clients().stream()
                .map(client -> new KnownClient(new ClientId(client.id()), sha256(client.token())))
                .toList();
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        Optional<ClientId> client = authenticate(request.getHeader(HttpHeaders.AUTHORIZATION));
        if (client.isEmpty()) {
            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
            response.setHeader(HttpHeaders.WWW_AUTHENTICATE, "Bearer");
            response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
            response.getOutputStream().write(UNAUTHORIZED.getBytes(StandardCharsets.UTF_8));
            return;
        }
        request.setAttribute(ClientId.ATTRIBUTE, client.get());
        chain.doFilter(request, response);
    }

    private Optional<ClientId> authenticate(@Nullable String header) {
        if (header == null
                || header.length() <= PREFIX.length()
                || !header.substring(0, PREFIX.length())
                        .toLowerCase(Locale.ROOT)
                        .equals(PREFIX)) {
            return Optional.empty();
        }
        byte[] presented = sha256(header.substring(PREFIX.length()).strip());
        // Every client is compared, so a match on the first costs the same as a match on the last.
        @Nullable ClientId found = null;
        for (KnownClient client : clients) {
            if (MessageDigest.isEqual(client.tokenDigest, presented)) {
                found = client.id;
            }
        }
        return Optional.ofNullable(found);
    }

    private static byte[] sha256(String token) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException e) {
            // Every Java platform must provide SHA-256.
            throw new IllegalStateException(e);
        }
    }

    /** A class, not a record: a record's array component would compare and print by identity. */
    private static final class KnownClient {
        private final ClientId id;
        private final byte[] tokenDigest;

        KnownClient(ClientId id, byte[] tokenDigest) {
            this.id = id;
            this.tokenDigest = tokenDigest;
        }
    }
}
