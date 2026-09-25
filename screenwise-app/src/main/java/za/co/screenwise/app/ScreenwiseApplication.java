package za.co.screenwise.app;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class ScreenwiseApplication {

    public static void main(String[] args) {
        SpringApplication.run(ScreenwiseApplication.class, args);
    }
}
