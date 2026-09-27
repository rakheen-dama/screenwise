package za.co.screenwise.app.platform;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Properties;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.config.YamlPropertiesFactoryBean;
import org.springframework.core.io.ClassPathResource;

/** Settings in application.yml whose loss would open a hole no other unit test would notice. */
class ApplicationConfigurationTest {

    private static Properties defaults() {
        var yaml = new YamlPropertiesFactoryBean();
        yaml.setResources(new ClassPathResource("application.yml"));
        return java.util.Objects.requireNonNull(yaml.getObject());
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
