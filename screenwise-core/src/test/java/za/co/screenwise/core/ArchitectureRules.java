package za.co.screenwise.core;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.library.dependencies.SlicesRuleDefinition.slices;

import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaConstructorCall;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;
import com.tngtech.archunit.library.GeneralCodingRules;
import java.util.Set;
import java.util.regex.Pattern;
import org.jspecify.annotations.NullMarked;
import za.co.screenwise.core.engine.SignalSource;

/** The rules core is held to, kept apart from the test that applies them so fixtures can prove each one fails. */
final class ArchitectureRules {

    static final ArchRule CORE_IS_PURE_JAVA = noClasses()
            .that()
            .resideInAPackage("za.co.screenwise.core..")
            .should()
            .dependOnClassesThat()
            .resideInAnyPackage(
                    "org.springframework..",
                    "java.sql..",
                    "javax.sql..",
                    "jakarta.servlet..",
                    "javax.servlet..",
                    "java.net.http..",
                    "org.apache.hc..",
                    "org.apache.http..",
                    "okhttp3..")
            .because("core is pure Java: no Spring, no JDBC, no servlet API and no HTTP client");

    // An allowlist, where CORE_IS_PURE_JAVA is a denylist: a library neither rule names still fails here.
    // Every library core may use is named on purpose: JSpecify (compile-time annotations, provided scope) and
    // ICU4J (Unicode data, ADR 0009). Adding one is a line in the PR saying why, and a line here.
    static final ArchRule CORE_DEPENDS_ONLY_ON_NAMED_LIBRARIES = classes()
            .that()
            .resideInAPackage("za.co.screenwise.core..")
            .should()
            .onlyDependOnClassesThat()
            .resideInAnyPackage("java..", "org.jspecify.annotations..", "com.ibm.icu..", "za.co.screenwise.core..")
            .because("core's runtime dependencies are the JDK and the libraries named here");

    // These classes open a file when their first constructor argument is a String: it is a file name, and the
    // call depends on no File or Path type.
    private static final DescribedPredicate<JavaConstructorCall> OPENS_A_FILE_BY_NAME =
            DescribedPredicate.describe("a constructor that opens a file by name", call -> {
                var target = call.getTarget();
                var parameters = target.getRawParameterTypes();
                return Set.of(
                                        "java.io.PrintWriter",
                                        "java.io.PrintStream",
                                        "java.util.Formatter",
                                        "java.util.zip.ZipFile",
                                        "java.util.jar.JarFile")
                                .contains(target.getOwner().getName())
                        && !parameters.isEmpty()
                        && parameters.getFirst().isEquivalentTo(String.class);
            });

    // screenwise-core/CLAUDE.md: no file I/O. Loaders take a Reader and the caller opens the file, so no class needs
    // an exception to this rule.
    static final ArchRule NO_FILE_SYSTEM = noClasses()
            .that()
            .resideInAPackage("za.co.screenwise.core..")
            .should()
            .dependOnClassesThat()
            .resideInAPackage("java.nio.file..")
            .orShould()
            .dependOnClassesThat()
            .haveNameMatching("java\\.io\\.(File|RandomAccess).*")
            .orShould()
            .callConstructorWhere(OPENS_A_FILE_BY_NAME)
            .because("core does no I/O; loaders read from a Reader the caller opens");

    static final ArchRule CORE_PACKAGES_ARE_FREE_OF_CYCLES = packagesFreeOfCycles("za.co.screenwise.core");

    // Stages depend on the engine package's contract types; orchestration sits in the root package and depends on
    // the stages. A cycle means a stage reached back into orchestration.
    static ArchRule packagesFreeOfCycles(String root) {
        return slices().matching(root + ".(*)..").should().beFreeOfCycles();
    }

    // ADR 0002: stages produce signals; only the policy package turns them into a verdict. Only the stage packages
    // are parameterised by root: the fixture test points them at archfixture.stages and relies on the real Verdict
    // and policy names staying hardcoded here.
    static final ArchRule STAGES_NEVER_DEPEND_ON_VERDICTS = stagesNeverDependOnVerdicts("za.co.screenwise.core");

    static ArchRule stagesNeverDependOnVerdicts(String root) {
        return noClasses()
                .that()
                .resideInAnyPackage(root + ".data..", root + ".match..", root + ".normalise..", root + ".vocab..")
                .should()
                .dependOnClassesThat()
                .haveFullyQualifiedName("za.co.screenwise.core.engine.Verdict")
                .orShould()
                .dependOnClassesThat()
                .resideInAPackage("za.co.screenwise.core.policy..")
                .because("ADR 0002: stages emit signals and evidence; only the policy package decides a verdict");
    }

    // Design section 9: restricted names are matched deterministically, never fuzzily and never by score. The
    // lexicon's machinery is where fuzzy matching lives (T-022), so the name path may not touch it or any source
    // of randomness. The root is a parameter so the fixture test can point the rule at archfixture.stages.
    static final ArchRule RESTRICTED_NAMES_ARE_DETERMINISTIC = restrictedNamesAreDeterministic("za.co.screenwise.core");

    static ArchRule restrictedNamesAreDeterministic(String root) {
        return noClasses()
                .that()
                .haveNameMatching(Pattern.quote(root + ".match.RestrictedName") + ".*")
                .should()
                .dependOnClassesThat()
                .haveNameMatching("za\\.co\\.screenwise\\.core\\..*\\.(Lexicon|MatchMode|.*Fuzzy).*")
                .orShould()
                .dependOnClassesThat()
                .haveNameMatching("java\\.util\\.(random\\..*|.*Random)|java\\.security\\.SecureRandom")
                .orShould()
                .callMethod(Math.class, "random")
                .orShould()
                .accessField(SignalSource.class, "LEXICON_FUZZY")
                .orShould()
                .accessField(SignalSource.class, "LEXICON_FUZZY_BENIGN")
                .because("design section 9: restricted names are deterministic and never fuzzy or scored");
    }

    static final ArchRule NO_STANDARD_STREAMS = GeneralCodingRules.NO_CLASSES_SHOULD_ACCESS_STANDARD_STREAMS;

    // Stricter than GeneralCodingRules.NO_CLASSES_SHOULD_USE_JAVA_UTIL_LOGGING, which only sees logger fields.
    static final ArchRule NO_JAVA_UTIL_LOGGING = noClasses()
            .should()
            .dependOnClassesThat()
            .resideInAPackage("java.util.logging..")
            .because("logging goes through SLF4J in the app, and core does not log");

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

    private ArchitectureRules() {}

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
