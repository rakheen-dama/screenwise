package za.co.screenwise.app;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import za.co.screenwise.app.lexicon.DataImportCommand;

@SpringBootApplication
@ConfigurationPropertiesScan
public class ScreenwiseApplication {

    public static void main(String[] args) {
        // The same jar imports curated data (docs/runbook/import.md) without starting the service.
        if (DataImportCommand.requested(args)) {
            System.exit(DataImportCommand.run(args));
        }
        SpringApplication.run(ScreenwiseApplication.class, args);
    }
}
