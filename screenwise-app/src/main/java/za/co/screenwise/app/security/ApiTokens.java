package za.co.screenwise.app.security;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.security.interfaces.RSAPublicKey;
import java.util.List;
import java.util.Objects;
import org.springframework.core.io.Resource;
import org.springframework.security.converter.RsaKeyConverters;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimNames;
import org.springframework.security.oauth2.jwt.JwtClaimValidator;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtIssuerValidator;
import org.springframework.security.oauth2.jwt.JwtTypeValidator;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.authentication.JwtGrantedAuthoritiesConverter;

/**
 * Builds the client API's token decoder and principal converter from {@link ApiAuthProperties}:
 * Spring's decoder and validators, our policy. A token is accepted only when its RS256 signature
 * verifies against the configured key, it has an expiry and is inside its validity window (Spring's
 * default clock skew), it names the configured issuer and audience, and it carries a non-blank
 * client id. With a configured key nothing touches the network; {@link ApiKeys} fetches keys from
 * the issuer when it has a JWKS endpoint instead (ADR 0010).
 */
final class ApiTokens {

    private ApiTokens() {}

    /** A decoder over the configured public key; {@link ApiKeys} decides between this and fetching. */
    static JwtDecoder decoder(ApiAuthProperties properties) {
        Resource location = Objects.requireNonNull(properties.publicKeyLocation(), "public-key-location");
        NimbusJwtDecoder decoder = NimbusJwtDecoder.withPublicKey(publicKey(location))
                .signatureAlgorithm(SignatureAlgorithm.RS256)
                .build();
        decoder.setJwtValidator(validator(properties));
        return decoder;
    }

    static OAuth2TokenValidator<Jwt> validator(ApiAuthProperties properties) {
        String audience = properties.audience();
        // Access tokens are typed JWT by most providers and at+jwt under RFC 9068; either, or none.
        JwtTypeValidator type = new JwtTypeValidator("JWT", "at+jwt", "application/at+jwt");
        type.setAllowEmpty(true);
        // Spring's defaults (timestamps, certificate binding) are added around these; our type rule
        // replaces its own.
        return JwtValidators.createDefaultWithValidators(List.<OAuth2TokenValidator<Jwt>>of(
                new JwtIssuerValidator(properties.issuer()),
                type,
                new JwtClaimValidator<Object>(JwtClaimNames.EXP, expiry -> expiry != null),
                new JwtClaimValidator<List<String>>(
                        JwtClaimNames.AUD, audiences -> audiences != null && audiences.contains(audience)),
                new JwtClaimValidator<Object>(
                        properties.clientIdClaim(), id -> id instanceof String value && !value.isBlank())));
    }

    /** Names the principal by the client-id claim and turns the authorities claim into {@code SCOPE_*}. */
    static JwtAuthenticationConverter converter(ApiAuthProperties properties) {
        JwtGrantedAuthoritiesConverter scopes = new JwtGrantedAuthoritiesConverter();
        scopes.setAuthoritiesClaimName(properties.authoritiesClaim());
        JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(scopes);
        converter.setPrincipalClaimName(properties.clientIdClaim());
        return converter;
    }

    private static RSAPublicKey publicKey(Resource location) {
        try (InputStream in = location.getInputStream()) {
            return RsaKeyConverters.x509().convert(in);
        } catch (IOException e) {
            throw new UncheckedIOException("screenwise.api.auth.public-key-location could not be read", e);
        }
    }
}
