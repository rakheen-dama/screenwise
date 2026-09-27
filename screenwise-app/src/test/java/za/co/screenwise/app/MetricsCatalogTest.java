package za.co.screenwise.app;

import static org.assertj.core.api.Assertions.assertThat;

import com.tngtech.archunit.core.domain.Dependency;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import io.micrometer.core.instrument.Meter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Tag;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import za.co.screenwise.app.decision.DecisionMeters;
import za.co.screenwise.app.screening.ScreeningMeters;

/**
 * Every meter the app registers, checked three ways: its tag keys are on an allow-list, so no
 * metric can grow a label that carries client text; it is documented in docs/runbook/metrics.md
 * with the same tags; and no class registers meters without being built here.
 */
class MetricsCatalogTest {

    private static final Path RUNBOOK = Path.of("../docs/runbook/metrics.md");

    /**
     * Tag keys whose values come from enums or fixed strings. A new key belongs here only when its
     * values cannot come from a request: never text, terms, profile names or client ids.
     */
    private static final Set<String> ALLOWED_TAG_KEYS =
            Set.of("category", "reason", "stage", "target_group", "text_type", "verdict");

    /**
     * An enum constant or a fixed identifier. A backstop only: a single word of text passes it. The
     * guarantee is that tag values are built from enums, with keys held to the allow-list.
     */
    private static final Pattern TAG_VALUE = Pattern.compile("[A-Za-z][A-Za-z0-9_]{0,63}");

    /**
     * Classes that register meters, each built by its feature's {@code *Meters} test helper, and
     * classes that only hand a registry on. A new class depending on {@link MeterRegistry} fails
     * {@link #everyClassThatTakesAMeterRegistryIsCovered()} until it is listed and built.
     */
    private static final Set<String> REGISTERING = Set.of(
            "za.co.screenwise.app.decision.DecisionWriter",
            "za.co.screenwise.app.decision.PartitionMaintenance",
            "za.co.screenwise.app.decision.RetentionJob",
            "za.co.screenwise.app.screening.ResultCache",
            "za.co.screenwise.app.screening.ScreeningMetrics",
            "za.co.screenwise.app.screening.SnapshotReloader",
            "za.co.screenwise.app.screening.VersionListener");

    private static final Set<String> PASSING_ON = Set.of(
            "za.co.screenwise.app.screening.EngineConfiguration", "za.co.screenwise.app.screening.SnapshotRefresh");

    private static MeterRegistry appMeters() {
        MeterRegistry meters = new SimpleMeterRegistry();
        DecisionMeters.registerAll(meters);
        ScreeningMeters.registerAll(meters);
        return meters;
    }

    /**
     * Each tag key outside {@link #ALLOWED_TAG_KEYS}, as {@code meter: key}, and each value that is
     * not an identifier, as {@code meter: key=<value>} (the value itself is never printed).
     */
    static List<String> tagsOffTheAllowList(MeterRegistry meters) {
        List<String> offList = new ArrayList<>();
        for (Meter meter : meters.getMeters()) {
            for (Tag tag : meter.getId().getTags()) {
                if (!ALLOWED_TAG_KEYS.contains(tag.getKey())) {
                    offList.add(meter.getId().getName() + ": " + tag.getKey());
                } else if (!TAG_VALUE.matcher(tag.getValue()).matches()) {
                    offList.add(meter.getId().getName() + ": " + tag.getKey() + "=<value>");
                }
            }
        }
        return offList;
    }

    /** Meter name to its tag keys. */
    private static Map<String, Set<String>> byName(MeterRegistry meters) {
        Map<String, Set<String>> names = new TreeMap<>();
        for (Meter meter : meters.getMeters()) {
            Set<String> keys = names.computeIfAbsent(meter.getId().getName(), name -> new TreeSet<>());
            meter.getId().getTags().forEach(tag -> keys.add(tag.getKey()));
        }
        return names;
    }

    /**
     * The runbook's table: metric name to tag keys. A row is {@code | `name` | type | tags | ...};
     * the tags cell holds keys separated by semicolons, each the first backticked word of its part
     * ({@code `reason` = `queue_full`, `stopped`; `stage`}).
     */
    private static Map<String, Set<String>> documented() throws IOException {
        Pattern row = Pattern.compile("^\\| `(screenwise\\.[a-z0-9._]+)` \\|[^|]+\\|([^|]*)\\|");
        Pattern key = Pattern.compile("^\\s*`([a-z_]+)`");
        Map<String, Set<String>> documented = new TreeMap<>();
        for (String line : Files.readAllLines(RUNBOOK)) {
            Matcher m = row.matcher(line);
            if (m.find()) {
                Set<String> keys = new TreeSet<>();
                for (String part : m.group(2).split(";", -1)) {
                    Matcher k = key.matcher(part);
                    if (k.find()) {
                        keys.add(k.group(1));
                    }
                }
                documented.put(m.group(1), keys);
            }
        }
        return documented;
    }

    @Test
    void everyTagKeyIsOnTheAllowList() {
        assertThat(tagsOffTheAllowList(appMeters())).isEmpty();
    }

    @Test
    void aMeterWithAFreeTextTagFailsTheAllowList() {
        MeterRegistry meters = appMeters();
        meters.counter("screenwise.fixture.leaky", "text", "zzmarker plonk");

        assertThat(tagsOffTheAllowList(meters)).containsExactly("screenwise.fixture.leaky: text");
    }

    @Test
    void anAllowedKeyCarryingFreeTextFailsToo() {
        MeterRegistry meters = appMeters();
        meters.counter("screenwise.fixture.leaky", "reason", "zzmarker plonk");

        assertThat(tagsOffTheAllowList(meters)).containsExactly("screenwise.fixture.leaky: reason=<value>");
    }

    @Test
    void theRunbookListsEveryMetricWithItsTagsAndNothingElse() throws IOException {
        assertThat(documented()).isEqualTo(byName(appMeters()));
    }

    @Test
    void everyClassThatTakesAMeterRegistryIsCovered() {
        Set<String> dependants = new ClassFileImporter()
                        .withImportOption(new ImportOption.DoNotIncludeTests())
                        .importPackages(ArchitectureRules.APP_ROOT)
                        .stream()
                        .filter(MetricsCatalogTest::dependsOnMeterRegistry)
                        .map(javaClass -> javaClass.getName().replaceFirst("\\$.*", ""))
                        .collect(Collectors.toCollection(TreeSet::new));

        Set<String> covered = new TreeSet<>(REGISTERING);
        covered.addAll(PASSING_ON);
        assertThat(dependants).isEqualTo(covered);
    }

    private static boolean dependsOnMeterRegistry(JavaClass javaClass) {
        for (Dependency dependency : javaClass.getDirectDependenciesFromSelf()) {
            if (dependency.getTargetClass().isEquivalentTo(MeterRegistry.class)) {
                return true;
            }
        }
        return false;
    }
}
