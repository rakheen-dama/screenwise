package za.co.screenwise.app.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.interfaces.RSAPublicKey;
import java.time.Duration;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.BadJwtException;

/** The decoder over a JWKS endpoint, served on loopback by the JDK's HTTP server. */
class ApiKeysTest {

    private static final KeyPair FIRST = ApiTokensTest.rsa();
    private static final KeyPair SECOND = ApiTokensTest.rsa();
    private static final ApiKeys.Fetch FAST = new ApiKeys.Fetch(Duration.ofMillis(500), Duration.ofMillis(500), false);

    private final List<RSAKey> published = new CopyOnWriteArrayList<>();
    private final AtomicInteger fetches = new AtomicInteger();
    private volatile Duration delay = Duration.ZERO;
    private @Nullable HttpServer server;
    private @Nullable ApiKeys keys;

    private static RSAKey jwk(KeyPair key, String kid) {
        return new RSAKey.Builder((RSAPublicKey) key.getPublic()).keyID(kid).build();
    }

    private static String token(KeyPair key, String kid) {
        return ApiTokensTest.token(
                key, new JWSHeader.Builder(JWSAlgorithm.RS256).keyID(kid).build(), claims -> {});
    }

    private URI serve() throws IOException {
        HttpServer http = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server = http;
        http.createContext("/certs", exchange -> {
            fetches.incrementAndGet();
            try {
                Thread.sleep(delay.toMillis());
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            byte[] body = new JWKSet(List.copyOf(published)).toString().getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        http.start();
        return URI.create("http://127.0.0.1:" + http.getAddress().getPort() + "/certs");
    }

    private ApiKeys keysFor(URI jwks) {
        var properties = new ApiAuthProperties(ApiTokensTest.ISSUER, ApiTokensTest.AUDIENCE, null, jwks, null, null);
        ApiKeys built = ApiKeys.from(properties, FAST);
        keys = built;
        return built;
    }

    @AfterEach
    void stop() {
        if (keys != null) {
            keys.close();
        }
        if (server != null) {
            server.stop(0);
        }
    }

    @Test
    void aTokenSignedWithAPublishedKeyDecodesAndWarmUpFetchedTheSetOnce() throws IOException {
        published.add(jwk(FIRST, "k1"));
        var keys = keysFor(serve());

        keys.warmUp();
        var jwt = keys.decoder().decode(token(FIRST, "k1"));
        keys.decoder().decode(token(FIRST, "k1"));

        assertThat(jwt.getClaimAsString("client_id")).isEqualTo("client-a");
        assertThat(fetches).hasValue(1);
    }

    @Test
    void aNewKeyIdIsFetchedWhenATokenNamesIt() throws IOException {
        published.add(jwk(FIRST, "k1"));
        var keys = keysFor(serve());
        keys.warmUp();

        published.add(jwk(SECOND, "k2"));

        assertThat(keys.decoder().decode(token(SECOND, "k2")).getClaimAsString("client_id"))
                .isEqualTo("client-a");
    }

    @Test
    void aTokenWhoseKeyIsNotPublishedIsRefused() throws IOException {
        published.add(jwk(FIRST, "k1"));
        var keys = keysFor(serve());

        assertThatThrownBy(() -> keys.decoder().decode(token(SECOND, "k1"))).isInstanceOf(BadJwtException.class);
    }

    @Test
    void withTheIssuerDownATokenIsRefusedNeverAllowedAndWarmUpDoesNotThrow() throws IOException {
        URI jwks = serve();
        Objects.requireNonNull(server).stop(0);
        server = null;
        var keys = keysFor(jwks);

        keys.warmUp();

        assertThatThrownBy(() -> keys.decoder().decode(token(FIRST, "k1"))).isInstanceOf(BadJwtException.class);
    }

    @Test
    void aSlowIssuerIsGivenUpOnAtTheTimeout() throws IOException {
        published.add(jwk(FIRST, "k1"));
        delay = Duration.ofMillis(1500);
        var keys = keysFor(serve());

        long started = System.nanoTime();
        assertThatThrownBy(() -> keys.decoder().decode(token(FIRST, "k1"))).isInstanceOf(BadJwtException.class);

        assertThat(Duration.ofNanos(System.nanoTime() - started)).isLessThan(Duration.ofSeconds(3));
    }

    @Test
    void theProductionFetchSettingsAreTwoSecondTimeoutsWithRateLimiting() {
        assertThat(ApiKeys.Fetch.DEFAULT.connectTimeout()).isEqualTo(Duration.ofSeconds(2));
        assertThat(ApiKeys.Fetch.DEFAULT.readTimeout()).isEqualTo(Duration.ofSeconds(2));
        assertThat(ApiKeys.Fetch.DEFAULT.rateLimited()).isTrue();
    }

    @Test
    void aConfiguredPublicKeyNeedsNoFetching() {
        var properties = ApiTokensTest.properties("client_id", "scope");
        var keys = ApiKeys.from(properties, ApiKeys.Fetch.DEFAULT);

        keys.warmUp();

        assertThat(keys.decoder().decode(ApiTokensTest.token(claims -> {})).getClaimAsString("client_id"))
                .isEqualTo("client-a");
        keys.close();
    }
}
