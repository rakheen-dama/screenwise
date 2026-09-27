package za.co.screenwise.core;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

@AnalyzeClasses(packages = "za.co.screenwise.core", importOptions = ImportOption.DoNotIncludeTests.class)
class CoreArchitectureTest {

    @ArchTest
    static final ArchRule coreIsPureJava = ArchitectureRules.CORE_IS_PURE_JAVA;

    @ArchTest
    static final ArchRule coreDependsOnlyOnNamedLibraries = ArchitectureRules.CORE_DEPENDS_ONLY_ON_NAMED_LIBRARIES;

    @ArchTest
    static final ArchRule corePackagesAreFreeOfCycles = ArchitectureRules.CORE_PACKAGES_ARE_FREE_OF_CYCLES;

    @ArchTest
    static final ArchRule stagesNeverDependOnVerdicts = ArchitectureRules.STAGES_NEVER_DEPEND_ON_VERDICTS;

    @ArchTest
    static final ArchRule restrictedNamesAreDeterministic = ArchitectureRules.RESTRICTED_NAMES_ARE_DETERMINISTIC;

    @ArchTest
    static final ArchRule noFileSystem = ArchitectureRules.NO_FILE_SYSTEM;

    @ArchTest
    static final ArchRule noStandardStreams = ArchitectureRules.NO_STANDARD_STREAMS;

    @ArchTest
    static final ArchRule noJavaUtilLogging = ArchitectureRules.NO_JAVA_UTIL_LOGGING;

    @ArchTest
    static final ArchRule everyPackageIsNullMarked = ArchitectureRules.EVERY_PACKAGE_IS_NULL_MARKED;
}
