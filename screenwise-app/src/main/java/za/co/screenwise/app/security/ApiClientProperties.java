package za.co.screenwise.app.security;

import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * The API clients the skeleton accepts, each with a static bearer token. Empty by default, so a
 * profile that configures none answers every {@code /v1} call with 401. Validated at start-up.
 *
 * @param clients the clients; ids and tokens are unique, tokens at least {@value #MIN_TOKEN_LENGTH}
 *     characters
 */
// SKELETON: completed by T-036 (OAuth2 client credentials replace static tokens)
@ConfigurationProperties("screenwise")
record ApiClientProperties(@DefaultValue List<Client> clients) {

    static final int MIN_TOKEN_LENGTH = 16;

    ApiClientProperties {
        clients = List.copyOf(clients);
        Set<String> ids = new HashSet<>();
        Set<String> tokens = new HashSet<>();
        for (int i = 0; i < clients.size(); i++) {
            Client client = clients.get(i);
            // Messages name the index, never a token.
            if (!ids.add(client.id())) {
                throw new IllegalArgumentException("screenwise.clients[" + i + "].id is a duplicate");
            }
            if (!tokens.add(client.token())) {
                throw new IllegalArgumentException("screenwise.clients[" + i + "].token is a duplicate");
            }
        }
    }

    /**
     * One client.
     *
     * @param id the client id recorded with its decisions
     * @param token its bearer token; a secret, never logged
     */
    record Client(String id, String token) {

        Client {
            Objects.requireNonNull(id, "id");
            Objects.requireNonNull(token, "token");
            if (id.isBlank()) {
                throw new IllegalArgumentException("screenwise.clients[].id must not be blank");
            }
            if (token.length() < MIN_TOKEN_LENGTH || token.isBlank()) {
                throw new IllegalArgumentException(
                        "screenwise.clients[].token must be at least " + MIN_TOKEN_LENGTH + " characters");
            }
        }

        @Override
        public String toString() {
            return "Client[id=" + id + ", token=<hidden>]";
        }
    }
}
