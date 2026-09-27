package za.co.screenwise.core;

import static org.assertj.core.api.Assertions.assertThat;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.lang.EvaluationResult;
import org.junit.jupiter.api.Test;
import za.co.screenwise.core.archfixture.OpensFileByName;
import za.co.screenwise.core.archfixture.OpensZipByName;
import za.co.screenwise.core.archfixture.UsesFileReader;
import za.co.screenwise.core.archfixture.UsesFileSystem;
import za.co.screenwise.core.archfixture.UsesHttpClient;
import za.co.screenwise.core.archfixture.UsesJavaUtilLogging;
import za.co.screenwise.core.archfixture.UsesJdbc;
import za.co.screenwise.core.archfixture.UsesStandardOut;
import za.co.screenwise.core.archfixture.UsesThirdPartyLibrary;
import za.co.screenwise.core.archfixture.cycle.a.Ping;
import za.co.screenwise.core.archfixture.cycle.b.Pong;
import za.co.screenwise.core.archfixture.stages.match.RestrictedNameAsFuzzySignal;
import za.co.screenwise.core.archfixture.stages.match.RestrictedNameByChance;
import za.co.screenwise.core.archfixture.stages.match.RestrictedNameViaLexicon;
import za.co.screenwise.core.archfixture.stages.match.ReturnsVerdict;
import za.co.screenwise.core.archfixture.stages.vocab.UsesPolicy;
import za.co.screenwise.core.match.LexiconMatch;
import za.co.screenwise.core.taxonomy.Severity;

/** Proves each rule in {@link ArchitectureRules} can fail, using fixtures that break it on purpose. */
class ArchitectureRulesTest {

    @Test
    void pureJavaRuleRejectsJdbc() {
        var result = ArchitectureRules.CORE_IS_PURE_JAVA.evaluate(importOf(UsesJdbc.class));

        assertThat(result.hasViolation()).isTrue();
        assertThat(details(result)).contains("java.sql.Connection");
    }

    @Test
    void pureJavaRuleRejectsHttpClient() {
        var result = ArchitectureRules.CORE_IS_PURE_JAVA.evaluate(importOf(UsesHttpClient.class));

        assertThat(result.hasViolation()).isTrue();
        assertThat(details(result)).contains("java.net.http.HttpClient");
    }

    @Test
    void pureJavaRuleAcceptsPlainJava() {
        assertThat(ArchitectureRules.CORE_IS_PURE_JAVA
                        .evaluate(importOf(Severity.class))
                        .hasViolation())
                .isFalse();
    }

    @Test
    void allowlistRejectsALibraryItDoesNotName() {
        var result =
                ArchitectureRules.CORE_DEPENDS_ONLY_ON_NAMED_LIBRARIES.evaluate(importOf(UsesThirdPartyLibrary.class));

        assertThat(result.hasViolation()).isTrue();
        assertThat(details(result)).contains("org.assertj.core.api.Assertions");
        assertThat(ArchitectureRules.CORE_IS_PURE_JAVA
                        .evaluate(importOf(UsesThirdPartyLibrary.class))
                        .hasViolation())
                .isFalse();
    }

    @Test
    void allowlistAcceptsCoreTypes() {
        var classes = new ClassFileImporter()
                .withImportOption(new ImportOption.DoNotIncludeTests())
                .importPackages("za.co.screenwise.core.taxonomy", "za.co.screenwise.core.engine");

        assertThat(ArchitectureRules.CORE_DEPENDS_ONLY_ON_NAMED_LIBRARIES
                        .evaluate(classes)
                        .hasViolation())
                .isFalse();
    }

    @Test
    void fileSystemRuleRejectsNioFiles() {
        var result = ArchitectureRules.NO_FILE_SYSTEM.evaluate(importOf(UsesFileSystem.class));

        assertThat(result.hasViolation()).isTrue();
        assertThat(details(result)).contains("java.nio.file.Files");
    }

    @Test
    void fileSystemRuleRejectsJavaIoFileClasses() {
        var result = ArchitectureRules.NO_FILE_SYSTEM.evaluate(importOf(UsesFileReader.class));

        assertThat(result.hasViolation()).isTrue();
        assertThat(details(result)).contains("java.io.FileReader");
    }

    @Test
    void fileSystemRuleRejectsConstructorsThatOpenAFileByName() {
        var result = ArchitectureRules.NO_FILE_SYSTEM.evaluate(importOf(OpensFileByName.class));

        assertThat(result.hasViolation()).isTrue();
        assertThat(details(result)).contains("java.io.PrintWriter.<init>");
    }

    @Test
    void fileSystemRuleRejectsArchivesOpenedByName() {
        var result = ArchitectureRules.NO_FILE_SYSTEM.evaluate(importOf(OpensZipByName.class));

        assertThat(result.hasViolation()).isTrue();
        assertThat(details(result)).contains("java.util.zip.ZipFile.<init>");
    }

    @Test
    void fileSystemRuleAcceptsReaders() {
        assertThat(ArchitectureRules.NO_FILE_SYSTEM
                        .evaluate(importOf(za.co.screenwise.core.data.LexiconLoader.class))
                        .hasViolation())
                .isFalse();
    }

    @Test
    void standardStreamsRuleRejectsSystemOut() {
        assertThat(ArchitectureRules.NO_STANDARD_STREAMS
                        .evaluate(importOf(UsesStandardOut.class))
                        .hasViolation())
                .isTrue();
    }

    @Test
    void loggingRuleRejectsJavaUtilLogging() {
        assertThat(ArchitectureRules.NO_JAVA_UTIL_LOGGING
                        .evaluate(importOf(UsesJavaUtilLogging.class))
                        .hasViolation())
                .isTrue();
    }

    @Test
    void nullMarkedRuleRejectsPackageWithoutAnnotation() {
        // The fixture package deliberately has no package-info.java.
        var classes = new ClassFileImporter().importPackages("za.co.screenwise.core.archfixture");
        var result = ArchitectureRules.EVERY_PACKAGE_IS_NULL_MARKED.evaluate(classes);

        assertThat(result.hasViolation()).isTrue();
        assertThat(details(result)).contains("has no @NullMarked package-info.java");
    }

    @Test
    void nullMarkedRuleAcceptsAnnotatedPackage() {
        var classes = new ClassFileImporter().importPackages("za.co.screenwise.core.taxonomy");

        assertThat(ArchitectureRules.EVERY_PACKAGE_IS_NULL_MARKED
                        .evaluate(classes)
                        .hasViolation())
                .isFalse();
    }

    @Test
    void noCyclesRuleRejectsPackagesThatDependOnEachOther() {
        var rule = ArchitectureRules.packagesFreeOfCycles("za.co.screenwise.core.archfixture.cycle");
        var result = rule.evaluate(new ClassFileImporter().importClasses(Ping.class, Pong.class));

        assertThat(result.hasViolation()).isTrue();
        assertThat(details(result)).contains("Cycle detected");
    }

    @Test
    void noCyclesRuleAcceptsOneWayDependencies() {
        var rule = ArchitectureRules.packagesFreeOfCycles("za.co.screenwise.core.archfixture.cycle");

        assertThat(rule.evaluate(importOf(Pong.class)).hasViolation()).isFalse();
    }

    @Test
    void stagesRuleRejectsAStageThatReturnsAVerdict() {
        var rule = ArchitectureRules.stagesNeverDependOnVerdicts("za.co.screenwise.core.archfixture.stages");
        var result = rule.evaluate(importOf(ReturnsVerdict.class));

        assertThat(result.hasViolation()).isTrue();
        assertThat(details(result)).contains("za.co.screenwise.core.engine.Verdict");
    }

    @Test
    void stagesRuleRejectsAStageThatUsesThePolicyPackage() {
        var rule = ArchitectureRules.stagesNeverDependOnVerdicts("za.co.screenwise.core.archfixture.stages");
        var result = rule.evaluate(importOf(UsesPolicy.class));

        assertThat(result.hasViolation()).isTrue();
        assertThat(details(result)).contains("za.co.screenwise.core.policy.PolicyInput");
    }

    @Test
    void stagesRuleAcceptsAStageThatEmitsSignals() {
        assertThat(ArchitectureRules.STAGES_NEVER_DEPEND_ON_VERDICTS
                        .evaluate(importOf(LexiconMatch.class))
                        .hasViolation())
                .isFalse();
    }

    @Test
    void restrictedNamesRuleRejectsANameMatcherThatConsultsTheLexicon() {
        var rule = ArchitectureRules.restrictedNamesAreDeterministic("za.co.screenwise.core.archfixture.stages");
        var result = rule.evaluate(importOf(RestrictedNameViaLexicon.class));

        assertThat(result.hasViolation()).isTrue();
        assertThat(details(result)).contains("za.co.screenwise.core.match.LexiconMatcher");
    }

    @Test
    void restrictedNamesRuleRejectsANameMatcherThatUsesRandomness() {
        var rule = ArchitectureRules.restrictedNamesAreDeterministic("za.co.screenwise.core.archfixture.stages");
        var result = rule.evaluate(importOf(RestrictedNameByChance.class));

        assertThat(result.hasViolation()).isTrue();
        assertThat(details(result))
                .contains("java.util.concurrent.ThreadLocalRandom")
                .contains("Math.random()");
    }

    @Test
    void restrictedNamesRuleRejectsANameMatcherThatReportsFuzzySignals() {
        var rule = ArchitectureRules.restrictedNamesAreDeterministic("za.co.screenwise.core.archfixture.stages");
        var result = rule.evaluate(importOf(RestrictedNameAsFuzzySignal.class));

        assertThat(result.hasViolation()).isTrue();
        assertThat(details(result))
                .contains("SignalSource.LEXICON_FUZZY>")
                .contains("SignalSource.LEXICON_FUZZY_BENIGN>");
    }

    @Test
    void restrictedNamesRuleAcceptsTheRealNameMatcher() {
        var classes = new ClassFileImporter()
                .withImportOption(new ImportOption.DoNotIncludeTests())
                .importPackages("za.co.screenwise.core.match");

        assertThat(ArchitectureRules.RESTRICTED_NAMES_ARE_DETERMINISTIC
                        .evaluate(classes)
                        .hasViolation())
                .isFalse();
    }

    private static JavaClasses importOf(Class<?> type) {
        return new ClassFileImporter().importClasses(type);
    }

    private static String details(EvaluationResult result) {
        return String.join("\n", result.getFailureReport().getDetails());
    }
}
