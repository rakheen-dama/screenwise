package za.co.screenwise.app.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import java.util.List;
import org.junit.jupiter.api.Test;

class ApiClientPropertiesTest {

    private static final String TOKEN = "0123456789abcdef";

    @Test
    void acceptsDistinctClients() {
        var properties = new ApiClientProperties(
                List.of(new ApiClientProperties.Client("a", TOKEN), new ApiClientProperties.Client("b", TOKEN + "x")));

        assertThat(properties.clients()).hasSize(2);
    }

    @Test
    void refusesDuplicateIdsAndTokensNamingOnlyTheIndex() {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> new ApiClientProperties(List.of(
                        new ApiClientProperties.Client("a", TOKEN), new ApiClientProperties.Client("a", TOKEN + "x"))))
                .withMessage("screenwise.clients[1].id is a duplicate");
        assertThatIllegalArgumentException()
                .isThrownBy(() -> new ApiClientProperties(List.of(
                        new ApiClientProperties.Client("a", TOKEN), new ApiClientProperties.Client("b", TOKEN))))
                .withMessage("screenwise.clients[1].token is a duplicate");
    }

    @Test
    void refusesBlankIdsAndShortOrBlankTokens() {
        assertThatIllegalArgumentException().isThrownBy(() -> new ApiClientProperties.Client(" ", TOKEN));
        assertThatIllegalArgumentException()
                .isThrownBy(() -> new ApiClientProperties.Client("a", TOKEN.substring(1)))
                .withMessageNotContaining(TOKEN.substring(1));
        assertThatIllegalArgumentException().isThrownBy(() -> new ApiClientProperties.Client("a", " ".repeat(16)));
    }

    @Test
    void toStringHidesTheToken() {
        assertThat(new ApiClientProperties.Client("a", TOKEN).toString()).doesNotContain(TOKEN);
    }

    @Test
    void clientIdMustNotBeBlank() {
        assertThatIllegalArgumentException().isThrownBy(() -> new ClientId(""));
    }
}
