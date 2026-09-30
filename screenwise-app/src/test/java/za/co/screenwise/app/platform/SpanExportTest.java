package za.co.screenwise.app.platform;

import static org.assertj.core.api.Assertions.assertThat;

import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import io.opentelemetry.sdk.trace.export.SpanExporter;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.config.YamlPropertiesFactoryBean;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;

/**
 * No span leaves the process (T-037 follow-up 1, T-039). Spans can carry an exception's message,
 * which may quote screened text, and console paths; so no exporter may be switched on until a span
 * scrubber drops those and a marker test proves it. When a hosting target brings a collector, that
 * scrubber lands first and this test changes with it.
 */
class SpanExportTest {

    @Test
    void noExporterLibraryIsOnTheClasspath() {
        // Positive control: the importer does find classes in the tracing SDK's jars.
        assertThat(new ClassFileImporter().importPackages("io.opentelemetry.sdk.trace.export"))
                .isNotEmpty();

        assertThat(new ClassFileImporter().importPackages("io.opentelemetry.exporter", "zipkin2.reporter"))
                .isEmpty();
    }

    @Test
    void theAppDefinesNoExporterOfItsOwn() {
        assertThat(new ClassFileImporter()
                        .withImportOption(new ImportOption.DoNotIncludeTests())
                        .importPackages("za.co.screenwise")
                        .that(DescribedPredicate.describe(
                                "span exporters", javaClass -> javaClass.isAssignableTo(SpanExporter.class))))
                .isEmpty();
    }

    @Test
    void noProfileConfiguresAnExportEndpoint() throws IOException {
        Resource[] files = new PathMatchingResourcePatternResolver().getResources("classpath*:application*.yml");
        assertThat(files).extracting(Resource::getFilename).contains("application.yml", "application-prod.yml");

        List<String> exportKeys = new ArrayList<>();
        for (Resource file : files) {
            var yaml = new YamlPropertiesFactoryBean();
            yaml.setResources(file);
            for (String key : Objects.requireNonNull(yaml.getObject()).stringPropertyNames()) {
                if (key.startsWith("management.otlp")
                        || key.startsWith("management.opentelemetry")
                        || key.startsWith("management.zipkin")) {
                    exportKeys.add(file.getFilename() + ": " + key);
                }
            }
        }

        assertThat(exportKeys).isEmpty();
    }
}
