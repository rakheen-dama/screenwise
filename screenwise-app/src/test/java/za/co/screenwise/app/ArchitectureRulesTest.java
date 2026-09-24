package za.co.screenwise.app;

import static org.assertj.core.api.Assertions.assertThat;

import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.lang.EvaluationResult;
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
    void springContextRuleRejectsSpringBootTestAndSpringExtension() {
        String details = details(ArchitectureRules.NO_SPRING_CONTEXT_TESTS.evaluate(
                new ClassFileImporter().importPackages(FIXTURE_ROOT + ".springcontext")));

        assertThat(details).contains("BootContextFixture").contains("SpringExtensionFixture");
    }

    @Test
    void springContextRuleAcceptsPlainTests() {
        assertThat(ArchitectureRules.NO_SPRING_CONTEXT_TESTS
                        .evaluate(new ClassFileImporter().importClasses(ArchitectureRulesTest.class))
                        .hasViolation())
                .isFalse();
    }

    @Test
    void fixtureExclusionDropsOnlyTheFixtures() {
        var classes = new ClassFileImporter()
                .withImportOption(new ArchitectureRules.ExcludeArchFixtures())
                .importPackages(ArchitectureRules.APP_ROOT);

        assertThat(classes.containPackage(FIXTURE_ROOT + ".springcontext")).isFalse();
        assertThat(classes.contain(ArchitectureRulesTest.class)).isTrue();
    }

    private static String details(EvaluationResult result) {
        return String.join("\n", result.getFailureReport().getDetails());
    }
}
