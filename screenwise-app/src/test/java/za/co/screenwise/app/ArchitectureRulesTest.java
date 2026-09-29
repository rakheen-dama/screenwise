package za.co.screenwise.app;

import static org.assertj.core.api.Assertions.assertThat;

import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.lang.EvaluationResult;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

/** Proves the app-specific rules fail on fixtures that break them, and only where they should. */
class ArchitectureRulesTest {

    private static final String FIXTURE_ROOT = "za.co.screenwise.app.archfixture";

    @Test
    void featureBoundaryRuleRejectsInternalsAndRepositoriesOfAnotherFeature() {
        String details = details(ArchitectureRules.featuresUseOnlyEachOthersPublishedApi(FIXTURE_ROOT)
                .evaluate(new ClassFileImporter().importPackages(FIXTURE_ROOT)));

        assertThat(details)
                .contains("AlphaService.reachesIntoRepository")
                .contains("beta.BetaRepository")
                .contains("AlphaService.reachesIntoInternals")
                .contains("beta.internal.BetaHelper");
    }

    @Test
    void featureBoundaryRuleAllowsPublishedApiAndOwnInternals() {
        String details = details(ArchitectureRules.featuresUseOnlyEachOthersPublishedApi(FIXTURE_ROOT)
                .evaluate(new ClassFileImporter().importPackages(FIXTURE_ROOT)));

        assertThat(details).doesNotContain("AlphaService.allowed");
    }

    @Test
    void springContextRuleRejectsSpringBootTestASliceAndSpringExtension() {
        String details = details(ArchitectureRules.NO_SPRING_CONTEXT_TESTS.evaluate(
                new ClassFileImporter().importPackages(FIXTURE_ROOT + ".springcontext")));

        assertThat(details)
                .contains("BootContextFixture")
                .contains("JsonSliceFixture")
                .contains("SpringExtensionFixture");
    }

    @Test
    void requestPathRuleRejectsJdbcTwoHopsAwayAndTheSnapshotSource() {
        String fixtures = FIXTURE_ROOT + ".requestpath";
        String details = details(ArchitectureRules.requestPathNeverWaitsOnTheDatabase(List.of(
                        fixtures + ".LeakyController",
                        fixtures + ".ReloadingController",
                        fixtures + ".CleanController"))
                .evaluate(new ClassFileImporter().importPackages(fixtures, ArchitectureRules.APP_ROOT + ".lexicon")));

        assertThat(details)
                .contains("LeakyController")
                .contains("org.springframework.jdbc.core.simple.JdbcClient")
                .contains("ReloadingController")
                .contains("lexicon.SnapshotSource")
                .doesNotContain("CleanController");
    }

    @Test
    void thinControllerRuleRejectsAnotherFeaturesServiceARepositoryAndCore() {
        String fixtures = FIXTURE_ROOT + ".thin";
        String details = details(ArchitectureRules.controllersAreThin(fixtures)
                .evaluate(new ClassFileImporter().importPackages(fixtures)));

        assertThat(details)
                .contains("FatController")
                .contains("thin.delta.DeltaService")
                .contains("thin.gamma.GammaRepository")
                .contains("za.co.screenwise.core.taxonomy.Severity")
                .doesNotContain("GammaController");
    }

    @Test
    void fixturesNeverRunAsTests() {
        ArchitectureRules.FIXTURES_NEVER_RUN.check(new ClassFileImporter().importPackages(FIXTURE_ROOT));
    }

    @Test
    void fixtureExclusionDropsExactlyTheFixtures() {
        Set<String> all = names(new ClassFileImporter().importPackages(ArchitectureRules.APP_ROOT));
        Set<String> kept = names(new ClassFileImporter()
                .withImportOption(new ArchitectureRules.ExcludeArchFixtures())
                .importPackages(ArchitectureRules.APP_ROOT));

        Set<String> dropped = new HashSet<>(all);
        dropped.removeAll(kept);
        assertThat(dropped).isNotEmpty().allMatch(name -> name.startsWith(FIXTURE_ROOT + "."));
        assertThat(kept).noneMatch(name -> name.startsWith(FIXTURE_ROOT + "."));
    }

    private static Set<String> names(JavaClasses classes) {
        return classes.stream().map(JavaClass::getName).collect(Collectors.toSet());
    }

    private static String details(EvaluationResult result) {
        return String.join("\n", result.getFailureReport().getDetails());
    }
}
