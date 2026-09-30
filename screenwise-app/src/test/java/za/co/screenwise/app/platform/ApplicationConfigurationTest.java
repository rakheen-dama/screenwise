package za.co.screenwise.app.platform;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Properties;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.config.YamlPropertiesFactoryBean;
import org.springframework.core.io.ClassPathResource;

/** Settings in application.yml whose loss would open a hole no other unit test would notice. */
class ApplicationConfigurationTest {

    private static Properties defaults() {
        return load("application.yml");
    }

    private static Properties load(String file) {
        var yaml = new YamlPropertiesFactoryBean();
        yaml.setResources(new ClassPathResource(file));
        return java.util.Objects.requireNonNull(yaml.getObject());
    }

    @Test
    void behindTheProxyTheSessionCookieIsSecureAndHttpsIsBelieved() {
        // The TLS terminator's X-Forwarded-Proto makes requests secure, which is also what turns on
        // Spring Security's HSTS header; staging.spec.ts proves both through prof-staging's proxy.
        Properties production = load("application-prod.yml");

        assertThat(production.getProperty("server.servlet.session.cookie.secure"))
                .isEqualTo("true");
        assertThat(production.getProperty("server.forward-headers-strategy")).isEqualTo("native");
    }

    @Test
    void theDefaultProfileNeitherTrustsForwardedHeadersNorMarksCookiesSecure() {
        // Without a proxy in front, a client could claim https; prof-dev runs on plain http.
        Properties properties = defaults();

        assertThat(properties.getProperty("server.forward-headers-strategy")).isNull();
        assertThat(properties.getProperty("server.servlet.session.cookie.secure"))
                .isNull();
    }

    @Test
    void healthDetailsAreShownOnlyToOperators() {
        Properties properties = defaults();

        assertThat(properties.getProperty("management.endpoint.health.show-details"))
                .isEqualTo("when-authorized");
        assertThat(properties.getProperty("management.endpoint.health.roles")).isEqualTo("SCOPE_screenwise.ops");
    }

    @Test
    void bodiesAreNeverReadBeforeSecurityOrPastTheCap() {
        // FormContentFilter reads PUT/PATCH/DELETE form bodies whole before Spring Security; multipart
        // parsing reads past RequestSizeFilter's counting stream. security.spec.ts proves the first.
        Properties properties = defaults();

        assertThat(properties.getProperty("spring.mvc.formcontent.filter.enabled"))
                .isEqualTo("false");
        assertThat(properties.getProperty("spring.servlet.multipart.enabled")).isEqualTo("false");
    }

    @Test
    void theDefaultProfileExposesOnlyHealthAndInfo() {
        assertThat(defaults().getProperty("management.endpoints.web.exposure.include"))
                .isEqualTo("health,info");
    }

    @Test
    void aSilentDatabaseFailsPooledCallsInsteadOfHangingThem() {
        // writer.spec.ts pauses Postgres and expects 503, not a hang (ADR 0011).
        Properties properties = defaults();

        assertThat(properties.getProperty("spring.datasource.hikari.connection-timeout"))
                .isEqualTo("3000");
        assertThat(properties.getProperty("spring.datasource.hikari.validation-timeout"))
                .isEqualTo("2000");
        assertThat(properties.getProperty("spring.datasource.hikari.data-source-properties.socketTimeout"))
                .isEqualTo("15");
    }
}
