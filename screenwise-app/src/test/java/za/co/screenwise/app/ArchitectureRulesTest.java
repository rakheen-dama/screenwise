package za.co.screenwise.app;

import static org.assertj.core.api.Assertions.assertThat;

import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.lang.EvaluationResult;
import org.junit.jupiter.api.Test;

/** Proves the feature-boundary rule fails on a fixture that breaks it, and only where it should. */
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

    private static String details(EvaluationResult result) {
        return String.join("\n", result.getFailureReport().getDetails());
    }
}
