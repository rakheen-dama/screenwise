package za.co.screenwise.app.platform;

import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Shared infrastructure beans. */
@Configuration(proxyBeanMethods = false)
class PlatformConfiguration {

    /** UTC: decision partitions and month boundaries are UTC. Tests pass a fixed clock instead. */
    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }
}
