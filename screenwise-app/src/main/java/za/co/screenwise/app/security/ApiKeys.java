package za.co.screenwise.app.security;

import com.nimbusds.jose.KeySourceException;
import com.nimbusds.jose.jwk.JWKMatcher;
import com.nimbusds.jose.jwk.JWKSelector;
import com.nimbusds.jose.jwk.source.JWKSource;
import com.nimbusds.jose.jwk.source.JWKSourceBuilder;
import com.nimbusds.jose.proc.SecurityContext;
import com.nimbusds.jose.util.DefaultResourceRetriever;
import java.io.Closeable;
import java.io.IOException;
import java.net.MalformedURLException;
import java.net.URI;
import java.time.Duration;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;

/**
 * The client API's token decoder and, when the issuer publishes a JWKS endpoint, the key source
 * behind it (ADR 0010 part 5). Fetched keys are cached and refreshed ahead of expiry in the
 * background, served through an issuer outage, and fetched with short timeouts; a token names an
 * unknown key only on rotation, and then the fetch is rate limited. The request path waits on the
 * issuer only then, for at most the timeouts, and a failure is 401, never an allowed call. The
 * issuer stays out of readiness: an outage must not take down instances that hold valid keys.
 */
final class ApiKeys implements AutoCloseable {

    private static final Logger log = LoggerFactory.getLogger(ApiKeys.class);

    /** Largest JWKS document accepted. */
    private static final int MAX_JWKS_BYTES = 64 * 1024;

    /**
     * How keys are fetched.
     *
     * @param connectTimeout connection timeout
     * @param readTimeout read timeout
     * @param rateLimited whether fetches for unknown key ids are rate limited (Nimbus: one per 30 s)
     */
    record Fetch(Duration connectTimeout, Duration readTimeout, boolean rateLimited) {
        static final Fetch DEFAULT = new Fetch(Duration.ofSeconds(2), Duration.ofSeconds(2), true);
    }

    private final JwtDecoder decoder;
    private final @Nullable JWKSource<SecurityContext> fetched;

    private ApiKeys(JwtDecoder decoder, @Nullable JWKSource<SecurityContext> fetched) {
        this.decoder = decoder;
        this.fetched = fetched;
    }

    static ApiKeys from(ApiAuthProperties properties, Fetch fetch) {
        URI jwkSetUri = properties.jwkSetUri();
        if (jwkSetUri == null) {
            return new ApiKeys(ApiTokens.decoder(properties), null);
        }
        JWKSource<SecurityContext> source;
        try {
            source = JWKSourceBuilder.<SecurityContext>create(
                            jwkSetUri.toURL(),
                            new DefaultResourceRetriever(
                                    (int) fetch.connectTimeout().toMillis(),
                                    (int) fetch.readTimeout().toMillis(),
                                    MAX_JWKS_BYTES))
                    // Scheduled, so a quiet instance refreshes too instead of waiting at expiry.
                    .refreshAheadCache(JWKSourceBuilder.DEFAULT_REFRESH_AHEAD_TIME, true)
                    .outageTolerant(true)
                    .rateLimited(fetch.rateLimited())
                    .build();
        } catch (MalformedURLException e) {
            throw new IllegalArgumentException("screenwise.api.auth.jwk-set-uri is not a URL", e);
        }
        NimbusJwtDecoder nimbus = NimbusJwtDecoder.withJwkSource(source)
                .jwsAlgorithm(SignatureAlgorithm.RS256)
                .build();
        nimbus.setJwtValidator(ApiTokens.validator(properties));
        return new ApiKeys(unavailableIsRejected(nimbus), source);
    }

    /**
     * A key fetch that failed surfaces as a plain {@link JwtException}, which Spring Security would
     * answer 500; the caller gets the same 401 as for any token we cannot verify.
     */
    private static JwtDecoder unavailableIsRejected(JwtDecoder decoder) {
        return token -> {
            try {
                return decoder.decode(token);
            } catch (BadJwtException e) {
                throw e;
            } catch (JwtException e) {
                // The cause says why (retrieval failed, rate limited); its message could name hosts.
                Throwable why = e.getCause() == null ? e : e.getCause();
                log.warn("Token issuer keys unavailable: {}", why.getClass().getName());
                throw new BadJwtException("issuer keys unavailable", e);
            }
        };
    }

    JwtDecoder decoder() {
        return decoder;
    }

    /** Fetches the key set once, so the first call does not pay for it; a failure only warns. */
    void warmUp() {
        if (fetched == null) {
            return;
        }
        try {
            int keys = fetched.get(new JWKSelector(new JWKMatcher.Builder().build()), null)
                    .size();
            log.info("Token issuer keys fetched: {}", keys);
        } catch (KeySourceException e) {
            log.warn(
                    "Token issuer keys not fetched at start-up ({}); calls are 401 until they are",
                    e.getClass().getName());
        }
    }

    @Override
    public void close() {
        if (fetched instanceof Closeable closeable) {
            try {
                closeable.close();
            } catch (IOException e) {
                log.debug("Closing the token key source failed", e);
            }
        }
    }
}
