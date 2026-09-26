package za.co.screenwise.app.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JOSEObjectType;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.PlainJWT;
import com.nimbusds.jwt.SignedJWT;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.Base64;
import java.util.Date;
import java.util.List;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtValidationException;

/** The decoder and converter called directly, with tokens signed by keys made for each run. */
class ApiTokensTest {

    static final String ISSUER = "https://issuer.test.invalid";
    static final String AUDIENCE = "screenwise-api";
    private static final KeyPair KEY = rsa();
    private static final KeyPair OTHER_KEY = rsa();

    static KeyPair rsa() {
        try {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
            generator.initialize(2048);
            return generator.generateKeyPair();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    static ByteArrayResource pem(KeyPair key) {
        String body = Base64.getMimeEncoder(64, "\n".getBytes(StandardCharsets.US_ASCII))
                .encodeToString(key.getPublic().getEncoded());
        return new ByteArrayResource(("-----BEGIN PUBLIC KEY-----\n" + body + "\n-----END PUBLIC KEY-----\n")
                .getBytes(StandardCharsets.US_ASCII));
    }

    static ApiAuthProperties properties(String clientIdClaim, String authoritiesClaim) {
        return new ApiAuthProperties(ISSUER, AUDIENCE, pem(KEY), clientIdClaim, authoritiesClaim);
    }

    private final JwtDecoder decoder = ApiTokens.decoder(properties("client_id", "scope"));

    /** A token that passes every check, adjusted by {@code change}. */
    static String token(KeyPair key, Consumer<JWTClaimsSet.Builder> change) {
        return token(key, new JWSHeader(JWSAlgorithm.RS256), change);
    }

    static String token(KeyPair key, JWSHeader header, Consumer<JWTClaimsSet.Builder> change) {
        Instant now = Instant.now();
        JWTClaimsSet.Builder claims = new JWTClaimsSet.Builder()
                .issuer(ISSUER)
                .audience(AUDIENCE)
                .subject("service-account-client-a")
                .claim("client_id", "client-a")
                .claim("scope", "screenwise.screen screenwise.read")
                .issueTime(Date.from(now))
                .expirationTime(Date.from(now.plusSeconds(300)));
        change.accept(claims);
        SignedJWT jwt = new SignedJWT(header, claims.build());
        try {
            jwt.sign(new RSASSASigner(key.getPrivate()));
        } catch (JOSEException e) {
            throw new IllegalStateException(e);
        }
        return jwt.serialize();
    }

    static String token(Consumer<JWTClaimsSet.Builder> change) {
        return token(KEY, change);
    }

    @Test
    void aValidTokenDecodes() {
        Jwt jwt = decoder.decode(token(claims -> {}));

        assertThat(jwt.getClaimAsString("client_id")).isEqualTo("client-a");
    }

    @Test
    void anExpiredTokenIsRefused() {
        Instant past = Instant.now().minusSeconds(3_600);
        String expired = token(
                claims -> claims.issueTime(Date.from(past.minusSeconds(300))).expirationTime(Date.from(past)));

        assertThatThrownBy(() -> decoder.decode(expired)).isInstanceOf(JwtValidationException.class);
    }

    @Test
    void aTokenNotYetValidIsRefused() {
        String early =
                token(claims -> claims.notBeforeTime(Date.from(Instant.now().plusSeconds(3_600))));

        assertThatThrownBy(() -> decoder.decode(early)).isInstanceOf(JwtValidationException.class);
    }

    @Test
    void aTokenWithoutAnExpiryIsRefused() {
        String forever = token(claims -> claims.expirationTime(null));

        assertThatThrownBy(() -> decoder.decode(forever)).isInstanceOf(JwtValidationException.class);
    }

    @Test
    void anotherIssuerIsRefused() {
        String foreign = token(claims -> claims.issuer("https://elsewhere.test.invalid"));

        assertThatThrownBy(() -> decoder.decode(foreign)).isInstanceOf(JwtValidationException.class);
    }

    @Test
    void anotherAudienceIsRefused() {
        String foreign = token(claims -> claims.audience("another-api"));

        assertThatThrownBy(() -> decoder.decode(foreign)).isInstanceOf(JwtValidationException.class);
    }

    @Test
    void oneOfSeveralAudiencesIsEnough() {
        String shared = token(claims -> claims.audience(List.of("another-api", AUDIENCE)));

        assertThat(decoder.decode(shared).getAudience()).contains(AUDIENCE);
    }

    @Test
    void aTokenWithoutTheClientIdClaimIsRefused() {
        String anonymous = token(claims -> claims.claim("client_id", null));

        assertThatThrownBy(() -> decoder.decode(anonymous)).isInstanceOf(JwtValidationException.class);
    }

    @Test
    void aBlankClientIdIsRefused() {
        String blank = token(claims -> claims.claim("client_id", " "));

        assertThatThrownBy(() -> decoder.decode(blank)).isInstanceOf(JwtValidationException.class);
    }

    @Test
    void aTokenSignedWithAnotherKeyIsRefused() {
        String forged = token(OTHER_KEY, claims -> {});

        assertThatThrownBy(() -> decoder.decode(forged)).isInstanceOf(BadJwtException.class);
    }

    @Test
    void anHmacTokenKeyedWithThePublicKeyIsRefused() throws JOSEException {
        // Algorithm confusion: HS256 with the public key's bytes as the secret.
        var claims = new JWTClaimsSet.Builder()
                .issuer(ISSUER)
                .audience(AUDIENCE)
                .claim("client_id", "client-a")
                .expirationTime(Date.from(Instant.now().plusSeconds(300)))
                .build();
        var jwt = new SignedJWT(new JWSHeader(JWSAlgorithm.HS256), claims);
        jwt.sign(new MACSigner(KEY.getPublic().getEncoded()));

        assertThatThrownBy(() -> decoder.decode(jwt.serialize())).isInstanceOf(BadJwtException.class);
    }

    @Test
    void anotherRsaAlgorithmWithTheRightKeyIsRefused() {
        for (JWSAlgorithm other : List.of(JWSAlgorithm.RS384, JWSAlgorithm.RS512, JWSAlgorithm.PS256)) {
            String token = token(KEY, new JWSHeader(other), claims -> {});

            assertThatThrownBy(() -> decoder.decode(token)).as(other.getName()).isInstanceOf(BadJwtException.class);
        }
    }

    @Test
    void accessTokensTypedJwtOrAtJwtOrUntypedAreAccepted() {
        for (JOSEObjectType type :
                List.of(JOSEObjectType.JWT, new JOSEObjectType("at+jwt"), new JOSEObjectType("application/at+jwt"))) {
            String token = token(
                    KEY, new JWSHeader.Builder(JWSAlgorithm.RS256).type(type).build(), claims -> {});

            assertThat(decoder.decode(token).getClaimAsString("client_id"))
                    .as(type.getType())
                    .isEqualTo("client-a");
        }
        assertThat(decoder.decode(token(claims -> {})).getClaimAsString("client_id"))
                .isEqualTo("client-a");
    }

    @Test
    void anotherTokenTypeIsRefused() {
        String idToken = token(
                KEY,
                new JWSHeader.Builder(JWSAlgorithm.RS256)
                        .type(new JOSEObjectType("dpop+jwt"))
                        .build(),
                claims -> {});

        assertThatThrownBy(() -> decoder.decode(idToken)).isInstanceOf(JwtValidationException.class);
    }

    @Test
    void anUnsignedTokenIsRefused() {
        var claims = new JWTClaimsSet.Builder()
                .issuer(ISSUER)
                .audience(AUDIENCE)
                .claim("client_id", "client-a")
                .expirationTime(Date.from(Instant.now().plusSeconds(300)))
                .build();
        String none = new PlainJWT(claims).serialize();

        assertThatThrownBy(() -> decoder.decode(none)).isInstanceOf(BadJwtException.class);
    }

    @Test
    void theClientIdComesFromTheConfiguredClaimAndScopesBecomeAuthorities() {
        var converter = ApiTokens.converter(properties("client_id", "scope"));

        var authentication = converter.convert(decoder.decode(token(claims -> {})));

        assertThat(authentication.getName()).isEqualTo("client-a");
        assertThat(authentication.getAuthorities())
                .extracting(GrantedAuthority::getAuthority)
                .filteredOn(authority -> authority.startsWith("SCOPE_"))
                .containsExactlyInAnyOrder("SCOPE_screenwise.screen", "SCOPE_screenwise.read");
    }

    @Test
    void anotherClaimCanNameTheClientAndCarryTheScopes() {
        var properties = properties("azp", "roles");
        var converter = ApiTokens.converter(properties);
        var entraLike = ApiTokens.decoder(properties)
                .decode(token(claims -> claims.claim("client_id", null)
                        .claim("azp", "client-b")
                        .claim("scope", null)
                        .claim("roles", List.of("screenwise.appeal"))));

        var authentication = converter.convert(entraLike);

        assertThat(authentication.getName()).isEqualTo("client-b");
        assertThat(authentication.getAuthorities())
                .extracting(GrantedAuthority::getAuthority)
                .filteredOn(authority -> authority.startsWith("SCOPE_"))
                .containsExactly("SCOPE_screenwise.appeal");
    }
}
