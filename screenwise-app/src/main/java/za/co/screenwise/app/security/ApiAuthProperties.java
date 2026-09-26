package za.co.screenwise.app.security;

import org.jspecify.annotations.Nullable;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.core.io.Resource;

/**
 * How client API tokens are validated (ADR 0010): OAuth2 client-credentials JWTs from one issuer,
 * for one audience, signed with the RSA key in {@code publicKeyLocation}. All three are required,
 * so a service with no issuer configured stops at start-up instead of answering every call with
 * 401. Claim names default to RFC 9068's and are configuration, because identity providers differ.
 *
 * @param issuer the {@code iss} every token must carry
 * @param audience a value the token's {@code aud} must contain
 * @param publicKeyLocation the issuer's RSA public key, PEM ({@code -----BEGIN PUBLIC KEY-----})
 * @param clientIdClaim the claim naming the API client; its value is the tenant key
 * @param authoritiesClaim the claim holding scopes, space-separated or a list
 */
@ConfigurationProperties("screenwise.api.auth")
record ApiAuthProperties(
        String issuer, String audience, Resource publicKeyLocation, String clientIdClaim, String authoritiesClaim) {

    static final String DEFAULT_CLIENT_ID_CLAIM = "client_id";
    static final String DEFAULT_AUTHORITIES_CLAIM = "scope";

    ApiAuthProperties(
            @Nullable String issuer,
            @Nullable String audience,
            @Nullable Resource publicKeyLocation,
            @Nullable String clientIdClaim,
            @Nullable String authoritiesClaim) {
        this.issuer = required(issuer, "issuer");
        this.audience = required(audience, "audience");
        if (publicKeyLocation == null || !publicKeyLocation.exists()) {
            throw new IllegalArgumentException(
                    "screenwise.api.auth.public-key-location must name the issuer's RSA public key (PEM)");
        }
        this.publicKeyLocation = publicKeyLocation;
        this.clientIdClaim = orDefault(clientIdClaim, DEFAULT_CLIENT_ID_CLAIM);
        this.authoritiesClaim = orDefault(authoritiesClaim, DEFAULT_AUTHORITIES_CLAIM);
    }

    private static String required(@Nullable String value, String name) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("screenwise.api.auth." + name + " is required: the service"
                    + " validates client tokens and does not start without an issuer (docs/runbook/prerequisites.md)");
        }
        return value;
    }

    private static String orDefault(@Nullable String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value;
    }
}
