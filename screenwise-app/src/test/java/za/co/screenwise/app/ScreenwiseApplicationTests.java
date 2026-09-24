package za.co.screenwise.app;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.health.contributor.HealthIndicator;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;

// The pool connects lazily, so the context starts without a database; nothing here queries it.
@SpringBootTest(properties = "spring.datasource.url=jdbc:postgresql://localhost:1/unused")
class ScreenwiseApplicationTests {

    @Autowired
    ApplicationContext context;

    @Test
    void contextLoadsWithTheReadinessGroupResolved() {
        // Start-up fails if a readiness group member does not exist, so reaching here proves the
        // group resolves; the bean name is the contributor name the group refers to.
        assertThat(context.getBean("db-extensions")).isInstanceOf(HealthIndicator.class);
    }
}
