package za.co.screenwise.app;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.Dependency;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.core.importer.Location;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;
import com.tngtech.archunit.library.GeneralCodingRules;
import java.util.List;
import java.util.Optional;
import org.jspecify.annotations.NullMarked;

/**
 * The rules the app is held to, kept apart from the test that applies them so fixtures can prove each one fails.
 * The rules shared with core are copies of core's and are fixture-tested there; the feature-boundary and
 * Spring-context rules are app-specific and fixture-tested here.
 */
final class ArchitectureRules {

    static final String APP_ROOT = "za.co.screenwise.app";

    static final ArchRule NO_STANDARD_STREAMS = GeneralCodingRules.NO_CLASSES_SHOULD_ACCESS_STANDARD_STREAMS;

    // Stricter than GeneralCodingRules.NO_CLASSES_SHOULD_USE_JAVA_UTIL_LOGGING, which only sees logger fields.
    static final ArchRule NO_JAVA_UTIL_LOGGING = noClasses()
            .should()
            .dependOnClassesThat()
            .resideInAPackage("java.util.logging..")
            .because("logging goes through SLF4J");

    static final ArchRule EVERY_PACKAGE_IS_NULL_MARKED =
            classes().should(beInANullMarkedPackage()).because("nullness is checked by NullAway in JSpecify mode");

    // ADR 0007: two test layers only. Applied to test classes.
    // Failsafe's default includes: *IT, IT*, *ITCase.
    static final ArchRule NO_INTEGRATION_TEST_CLASSES = classes()
            .should()
            .haveSimpleNameNotEndingWith("IT")
            .andShould()
            .haveSimpleNameNotStartingWith("IT")
            .andShould()
            .haveSimpleNameNotEndingWith("ITCase")
            .because("ADR 0007: boundary behaviour is proven by Playwright against prof-test, not *IT classes");

    static final ArchRule NO_TESTCONTAINERS = noClasses()
            .should()
            .dependOnClassesThat()
            .resideInAPackage("org.testcontainers..")
            .because("ADR 0007: no Testcontainers in the Maven build");

    // ADR 0007: no Spring context in unit tests. @BootstrapWith sits on @SpringBootTest and on every Boot slice
    // annotation; the package ban catches SpringExtension, @ContextConfiguration and @MockitoBean.
    static final ArchRule NO_SPRING_CONTEXT_TESTS = noClasses()
            .should()
            .beMetaAnnotatedWith("org.springframework.test.context.BootstrapWith")
            .orShould()
            .dependOnClassesThat()
            .resideInAPackage("org.springframework.test.context..")
            .because("ADR 0007: the Spring context is proven by the prof-test stack starting, not by @SpringBootTest");

    // ExcludeArchFixtures hides archfixture from the rules above, so nothing there may be something Surefire runs.
    // These are Surefire's default includes.
    static final ArchRule FIXTURES_NEVER_RUN = classes()
            .that()
            .resideInAPackage(APP_ROOT + ".archfixture..")
            .should()
            .haveSimpleNameNotStartingWith("Test")
            .andShould()
            .haveSimpleNameNotEndingWith("Test")
            .andShould()
            .haveSimpleNameNotEndingWith("Tests")
            .andShould()
            .haveSimpleNameNotEndingWith("TestCase")
            .because(
                    "fixtures break rules on purpose and are excluded from the test-layer checks, so they must never run");

    /** Leaves out the fixtures that break rules on purpose, so the rules can run over every other test class. */
    static final class ExcludeArchFixtures implements ImportOption {
        @Override
        public boolean includes(Location location) {
            return !location.contains("/za/co/screenwise/app/archfixture/");
        }
    }

    /** The classes a first call runs through, and everything they use (ADR 0003, ADR 0011). */
    static final List<String> REQUEST_PATH =
            List.of(APP_ROOT + ".screening.ScreenController", APP_ROOT + ".screening.ScreeningService");

    static final ArchRule REQUEST_PATH_NEVER_WAITS_ON_THE_DATABASE = requestPathNeverWaitsOnTheDatabase(REQUEST_PATH);

    /**
     * The request path never reaches JDBC or the snapshot's source, directly or through anything it
     * uses: persistence is the decision writer's, behind an interface. Scoped to the entry points
     * rather than the screening package, because {@code SnapshotReloader} lives there and reads the
     * source by design. Import only app classes, so framework internals are not followed.
     */
    static ArchRule requestPathNeverWaitsOnTheDatabase(List<String> entryPoints) {
        return noClasses()
                .that(DescribedPredicate.describe(
                        "are the request path's entry points", javaClass -> entryPoints.contains(javaClass.getName())))
                .should()
                .transitivelyDependOnClassesThat()
                .resideInAnyPackage("java.sql..", "javax.sql..", "org.springframework.jdbc..")
                .orShould()
                .transitivelyDependOnClassesThat()
                .haveFullyQualifiedName(APP_ROOT + ".lexicon.SnapshotSource")
                .because("the screening hot path never waits on the database (ADR 0003, ADR 0011)");
    }

    /** Packages a controller may use whatever its feature: the language, collections, Spring web, API annotations. */
    private static final List<String> CONTROLLER_LIBRARIES = List.of(
            "java.lang",
            "java.util",
            // Annotations, binding and ResponseStatusException; not web.client, which would be network I/O.
            "org.springframework.web.bind",
            "org.springframework.web.server",
            "org.springframework.http",
            "org.jspecify",
            "io.swagger.v3.oas.annotations");

    /**
     * Controllers are thin: validate, call one application service, map the result. A {@code @RestController} may
     * use its own feature's services, records from any feature's root package (request and response bodies such as
     * {@code DecisionResponse}, and {@code ClientId}), {@code platform}, Spring web and the language. Another
     * feature's service, a repository, a helper or the engine means business logic has moved into the controller.
     */
    static ArchRule controllersAreThin(String root) {
        return classes()
                .that()
                .resideInAPackage(root + "..")
                .and()
                .areAnnotatedWith("org.springframework.web.bind.annotation.RestController")
                .should(useOnlyTheirServiceBodiesPlatformAndSpringWeb(root))
                .because(
                        "controllers validate, call one application service and map the result (screenwise-app/CLAUDE.md)");
    }

    private static ArchCondition<JavaClass> useOnlyTheirServiceBodiesPlatformAndSpringWeb(String root) {
        return new ArchCondition<>("use only their feature's service, bodies, platform and Spring web") {
            @Override
            public void check(JavaClass controller, ConditionEvents events) {
                for (Dependency dependency : controller.getDirectDependenciesFromSelf()) {
                    JavaClass target = dependency.getTargetClass().getBaseComponentType();
                    if (!controllerMayUse(root, controller, target)) {
                        events.add(SimpleConditionEvent.violated(dependency, dependency.getDescription()));
                    }
                }
            }
        };
    }

    private static boolean controllerMayUse(String root, JavaClass controller, JavaClass target) {
        String targetPackage = target.getPackageName();
        if (target.isPrimitive()
                || target.equals(controller)
                || inOrUnder(targetPackage, root + ".platform")
                || CONTROLLER_LIBRARIES.stream().anyMatch(library -> inOrUnder(targetPackage, library))) {
            return true;
        }
        if (targetPackage.equals(controller.getPackageName())) {
            return target.isRecord() || target.isAnnotatedWith("org.springframework.stereotype.Service");
        }
        Optional<String> feature = featureOf(root, target);
        return feature.isPresent() && targetPackage.equals(root + "." + feature.get()) && target.isRecord();
    }

    private ArchitectureRules() {}

    /**
     * A class in feature {@code <root>.a} may use from feature {@code <root>.b} only types in b's root package that
     * are not repositories, entities or mappers. Sub-packages of a feature are its internals.
     */
    static ArchRule featuresUseOnlyEachOthersPublishedApi(String root) {
        return classes()
                .that()
                .resideInAPackage(root + "..")
                .should(useOnlyPublishedApiOfOtherFeatures(root))
                .because("feature packages talk through application services, never each other's internals");
    }

    private static ArchCondition<JavaClass> useOnlyPublishedApiOfOtherFeatures(String root) {
        return new ArchCondition<>("use only the published API of other features") {
            @Override
            public void check(JavaClass origin, ConditionEvents events) {
                Optional<String> from = featureOf(root, origin);
                if (from.isEmpty()) {
                    return;
                }
                for (Dependency dependency : origin.getDirectDependenciesFromSelf()) {
                    JavaClass target = dependency.getTargetClass().getBaseComponentType();
                    Optional<String> to = featureOf(root, target);
                    if (to.isPresent() && !to.equals(from) && isInternal(root, to.get(), target)) {
                        events.add(SimpleConditionEvent.violated(dependency, dependency.getDescription()));
                    }
                }
            }
        };
    }

    private static boolean inOrUnder(String packageName, String prefix) {
        return packageName.equals(prefix) || packageName.startsWith(prefix + ".");
    }

    private static Optional<String> featureOf(String root, JavaClass javaClass) {
        String packageName = javaClass.getPackageName();
        if (!packageName.startsWith(root + ".")) {
            return Optional.empty();
        }
        String rest = packageName.substring(root.length() + 1);
        int dot = rest.indexOf('.');
        return Optional.of(dot < 0 ? rest : rest.substring(0, dot));
    }

    private static boolean isInternal(String root, String feature, JavaClass target) {
        String name = target.getSimpleName();
        return !target.getPackageName().equals(root + "." + feature)
                || name.endsWith("Repository")
                || name.endsWith("Entity")
                || name.endsWith("Mapper")
                || target.isAnnotatedWith("org.springframework.stereotype.Repository");
    }

    private static ArchCondition<JavaClass> beInANullMarkedPackage() {
        return new ArchCondition<>("be in a package whose package-info.java is @NullMarked") {
            @Override
            public void check(JavaClass javaClass, ConditionEvents events) {
                if (!javaClass.getPackage().isAnnotatedWith(NullMarked.class)) {
                    events.add(SimpleConditionEvent.violated(
                            javaClass,
                            javaClass.getName() + " is in " + javaClass.getPackageName()
                                    + ", which has no @NullMarked package-info.java"));
                }
            }
        };
    }
}
