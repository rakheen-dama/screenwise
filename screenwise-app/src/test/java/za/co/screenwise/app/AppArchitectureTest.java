package za.co.screenwise.app;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

@AnalyzeClasses(packages = ArchitectureRules.APP_ROOT, importOptions = ImportOption.DoNotIncludeTests.class)
class AppArchitectureTest {

    @ArchTest
    static final ArchRule featuresUseOnlyEachOthersPublishedApi =
            ArchitectureRules.featuresUseOnlyEachOthersPublishedApi(ArchitectureRules.APP_ROOT);

    @ArchTest
    static final ArchRule controllersAreThin = ArchitectureRules.controllersAreThin(ArchitectureRules.APP_ROOT);

    @ArchTest
    static final ArchRule requestPathNeverWaitsOnTheDatabase =
            ArchitectureRules.REQUEST_PATH_NEVER_WAITS_ON_THE_DATABASE;

    @ArchTest
    static final ArchRule noStandardStreams = ArchitectureRules.NO_STANDARD_STREAMS;

    @ArchTest
    static final ArchRule noJavaUtilLogging = ArchitectureRules.NO_JAVA_UTIL_LOGGING;

    @ArchTest
    static final ArchRule everyPackageIsNullMarked = ArchitectureRules.EVERY_PACKAGE_IS_NULL_MARKED;
}
