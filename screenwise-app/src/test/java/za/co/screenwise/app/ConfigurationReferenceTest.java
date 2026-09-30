package za.co.screenwise.app;

import static org.assertj.core.api.Assertions.assertThat;

import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import java.io.IOException;
import java.lang.reflect.AnnotatedElement;
import java.lang.reflect.Method;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.RecordComponent;
import java.lang.reflect.Type;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collection;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.scheduling.annotation.Scheduled;

/**
 * docs/runbook/configuration.md lists every property the app binds, with the environment variable
 * that sets it, and names no {@code screenwise.*} property the app does not bind. Bound means a
 * component of a {@code @ConfigurationProperties} record, walked into nested records (map keys
 * written {@code <name>}, indices of a list of records {@code [n]}), or a {@code ${...}} placeholder in
 * {@code @Scheduled} or a {@code @ConditionalOnProperty} name.
 */
class ConfigurationReferenceTest {

    private static final Path REFERENCE = Path.of("../docs/runbook/configuration.md");

    /** A table row: {@code | `property` | `ENV_VAR` | ...}, or an em dash where no variable can set it. */
    private static final Pattern ROW = Pattern.compile("^\\| `([^`]+)` \\| (?:`([^`]+)`|—) \\|");

    private static final Pattern PLACEHOLDER = Pattern.compile("\\$\\{([^:}]+)");

    static Set<String> bound() {
        Set<String> names = new TreeSet<>();
        new ClassFileImporter()
                        .withImportOption(new ImportOption.DoNotIncludeTests())
                        .importPackages(ArchitectureRules.APP_ROOT)
                        .stream()
                        .map(JavaClass::reflect)
                        .forEach(type -> {
                            ConfigurationProperties properties = type.getAnnotation(ConfigurationProperties.class);
                            if (properties != null) {
                                String prefix =
                                        properties.prefix().isEmpty() ? properties.value() : properties.prefix();
                                components(prefix, type, names);
                            }
                            conditions(type, names);
                            for (Method method : type.getDeclaredMethods()) {
                                conditions(method, names);
                                Scheduled scheduled = method.getAnnotation(Scheduled.class);
                                if (scheduled != null) {
                                    Stream.of(
                                                    scheduled.cron(),
                                                    scheduled.zone(),
                                                    scheduled.fixedDelayString(),
                                                    scheduled.fixedRateString(),
                                                    scheduled.initialDelayString())
                                            .forEach(value -> placeholders(value, names));
                                }
                            }
                        });
        return names;
    }

    private static void components(String path, Class<?> record, Set<String> names) {
        assertThat(record.isRecord())
                .as("%s binds %s but is not a record; walk its properties here", record.getName(), path)
                .isTrue();
        for (RecordComponent component : record.getRecordComponents()) {
            property(path + "." + kebab(component.getName()), component.getGenericType(), names);
        }
    }

    private static void property(String name, Type type, Set<String> names) {
        if (type instanceof ParameterizedType generic && generic.getRawType() instanceof Class<?> raw) {
            if (Map.class.isAssignableFrom(raw)) {
                property(name + ".<name>", generic.getActualTypeArguments()[1], names);
                return;
            }
            // A list of plain values is one property (comma-separated); a list of records is indexed.
            if (Collection.class.isAssignableFrom(raw) && ours(generic.getActualTypeArguments()[0])) {
                property(name + "[n]", generic.getActualTypeArguments()[0], names);
                return;
            }
        }
        if (ours(type)) {
            components(name, (Class<?>) type, names);
            return;
        }
        names.add(name);
    }

    private static boolean ours(Type type) {
        return type instanceof Class<?> nested
                && nested.isRecord()
                && nested.getName().startsWith("za.co.screenwise.");
    }

    private static void conditions(AnnotatedElement element, Set<String> names) {
        ConditionalOnProperty condition = element.getAnnotation(ConditionalOnProperty.class);
        if (condition != null) {
            String prefix = condition.prefix().isEmpty() ? "" : condition.prefix() + ".";
            Stream.concat(Stream.of(condition.name()), Stream.of(condition.value()))
                    .forEach(name -> names.add(prefix + name));
        }
    }

    private static void placeholders(String value, Set<String> names) {
        Matcher m = PLACEHOLDER.matcher(value);
        while (m.find()) {
            names.add(m.group(1));
        }
    }

    static String kebab(String camel) {
        return camel.replaceAll("([a-z0-9])([A-Z])", "$1-$2").toLowerCase(java.util.Locale.ROOT);
    }

    /**
     * Spring's relaxed binding from the environment: dots become underscores, dashes go, all upper
     * case; a list index is a number between underscores ({@code [n]} is written {@code _<N>}).
     */
    static String environmentVariable(String property) {
        return property.replace("[n]", "_<n>")
                .replace("-", "")
                .replace('.', '_')
                .toUpperCase(java.util.Locale.ROOT);
    }

    /** Documented property to its environment variable, or {@code null} where the row has an em dash. */
    private static Map<String, String> documented() throws IOException {
        Map<String, String> documented = new TreeMap<>();
        for (String line : Files.readAllLines(REFERENCE)) {
            Matcher m = ROW.matcher(line);
            if (m.find()) {
                documented.put(m.group(1), m.group(2));
            }
        }
        return documented;
    }

    @Test
    void theReferenceListsEveryBoundProperty() throws IOException {
        assertThat(documented().keySet()).containsAll(bound());
    }

    @Test
    void everyDocumentedScreenwisePropertyIsBound() throws IOException {
        Set<String> screenwise = new TreeSet<>(documented().keySet());
        screenwise.removeIf(name -> !name.startsWith("screenwise."));

        assertThat(bound()).containsAll(screenwise);
    }

    @Test
    void everyEnvironmentVariableIsTheOneSpringDerives() throws IOException {
        documented().forEach((property, variable) -> {
            if (variable != null) {
                assertThat(variable).as(property).isEqualTo(environmentVariable(property));
            }
        });
    }

    @Test
    void theWalkReachesNestedRecordsMapsAndLists() {
        // One of each shape, so a walk that stopped early could not pass the containment test by accident.
        assertThat(bound())
                .contains(
                        "screenwise.api.rate-limits.screen.per-second",
                        "screenwise.api.rate-limits.clients.<name>.deep-review.capacity",
                        "screenwise.console.users[n].roles",
                        "screenwise.retention.schedule",
                        "screenwise.deep-review.provider");
    }

    @Test
    void namesFollowSpringsRules() {
        assertThat(kebab("reconnectMaxDelay")).isEqualTo("reconnect-max-delay");
        assertThat(environmentVariable("screenwise.api.rate-limits.screen.per-second"))
                .isEqualTo("SCREENWISE_API_RATELIMITS_SCREEN_PERSECOND");
        assertThat(environmentVariable("screenwise.console.users[n].username"))
                .isEqualTo("SCREENWISE_CONSOLE_USERS_<N>_USERNAME");
    }
}
