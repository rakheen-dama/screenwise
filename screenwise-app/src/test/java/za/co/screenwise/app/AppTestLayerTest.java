package za.co.screenwise.app;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

@AnalyzeClasses(packages = ArchitectureRules.APP_ROOT, importOptions = ImportOption.OnlyIncludeTests.class)
class AppTestLayerTest {

    @ArchTest
    static final ArchRule noIntegrationTestClasses = ArchitectureRules.NO_INTEGRATION_TEST_CLASSES;

    @ArchTest
    static final ArchRule noTestcontainers = ArchitectureRules.NO_TESTCONTAINERS;
}
