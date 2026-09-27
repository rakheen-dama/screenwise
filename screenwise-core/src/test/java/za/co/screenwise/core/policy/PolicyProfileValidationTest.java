package za.co.screenwise.core.policy;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import za.co.screenwise.core.engine.EvidenceRef;
import za.co.screenwise.core.engine.ReasonCode;
import za.co.screenwise.core.engine.Verdict;
import za.co.screenwise.core.taxonomy.Category;

/** Invalid profiles fail to build with messages that name the field and never echo a value. */
class PolicyProfileValidationTest {

    private static final SeverityThresholds ANY = SeverityThresholds.all(Thresholds.PASS);
    private static final Uncertainty UNCERTAINTY = new Uncertainty(0.6, 0.9);

    private static PolicyProfile.Builder complete(String name, long version) {
        PolicyProfile.Builder builder = PolicyProfile.builder(name, version).uncertainty(UNCERTAINTY);
        for (Category category : Category.values()) {
            if (category != Category.RESTRICTED_NAME) {
                builder.rule(category, ANY);
            }
        }
        return builder;
    }

    @Test
    void aCompleteProfileBuildsAndCopiesItsParts() {
        PolicyProfile profile = complete("p", 2).verifiedOwners(Set.of("RN-7")).build();

        assertThat(profile.name()).isEqualTo("p");
        assertThat(profile.version()).isEqualTo(2);
        assertThat(profile.uncertainty()).isEqualTo(UNCERTAINTY);
        assertThat(profile.verifiedOwners()).containsExactly("RN-7");
        assertThat(profile.rules()).hasSize(Category.values().length - 1);
        assertThat(profile.rules()).doesNotContainKey(Category.RESTRICTED_NAME);
        assertThatThrownBy(() -> profile.rules().put(Category.PROFANITY, ANY))
                .isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    void equalityIsStructuralWhateverMapTypeBuiltIt() {
        PolicyProfile fromBuilder = complete("p", 1).build();
        Map<Category, SeverityThresholds> plain = Map.copyOf(fromBuilder.rules());
        PolicyProfile fromMap = new PolicyProfile("p", 1, plain, UNCERTAINTY, Set.of());

        assertThat(fromMap).isEqualTo(fromBuilder);
        assertThat(fromMap.hashCode()).isEqualTo(fromBuilder.hashCode());
    }

    @Test
    void theNameAndVersionAreChecked() {
        assertThatThrownBy(() -> complete(" ", 1).build())
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("name must not be blank");
        assertThatThrownBy(() -> complete("p", 0).build())
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("version must be at least 1");
    }

    @Test
    void everyCategoryButRestrictedNamesNeedsThresholds() {
        Map<Category, SeverityThresholds> rules =
                new EnumMap<>(complete("p", 1).build().rules());
        rules.remove(Category.INSULT);

        assertThatThrownBy(() -> new PolicyProfile("p", 1, rules, UNCERTAINTY, Set.of()))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("thresholds for category INSULT are missing");
        assertThatThrownBy(() ->
                        PolicyProfile.builder("p", 1).uncertainty(UNCERTAINTY).build())
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("thresholds for category PROFANITY are missing");
    }

    @Test
    void restrictedNamesTakeNoThresholdsBecauseRuleOneDecidesThem() {
        assertThatThrownBy(() ->
                        complete("p", 1).rule(Category.RESTRICTED_NAME, ANY).build())
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("category RESTRICTED_NAME takes no thresholds: rule 1 decides restricted names");
    }

    @Test
    void theUncertaintyRuleIsRequired() {
        PolicyProfile.Builder builder = PolicyProfile.builder("p", 1);
        for (Category category : Category.values()) {
            if (category != Category.RESTRICTED_NAME) {
                builder.rule(category, ANY);
            }
        }

        assertThatThrownBy(builder::build)
                .isInstanceOf(NullPointerException.class)
                .hasMessage("uncertainty");
    }

    @Test
    void verifiedOwnerIdsAreNeverBlank() {
        assertThatThrownBy(() -> complete("p", 1).verifiedOwners(Set.of(" ")).build())
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("verifiedOwners must not contain a blank id");
    }

    @Test
    void decisionsAndInputsValidateTheirParts() {
        assertThatThrownBy(() -> new PolicyDecision(Verdict.BLOCK, 1.0, List.of()))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("BLOCK requires at least one reason code");
        assertThatThrownBy(() -> new PolicyDecision(Verdict.ALLOW, 1.5, List.of()))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("confidence must be in [0, 1]");
        assertThatThrownBy(() -> new PolicyDecision(Verdict.ALLOW, Double.NaN, List.of()))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(new PolicyDecision(Verdict.ALLOW, -0.0, List.of()))
                .isEqualTo(new PolicyDecision(Verdict.ALLOW, 0.0, List.of(), List.of()));
        assertThat(new PolicyDecision(
                                Verdict.ALLOW,
                                1.0,
                                List.of(ReasonCode.UNCERTAIN, ReasonCode.RESTRICTED_NAME, ReasonCode.UNCERTAIN))
                        .reasonCodes())
                .containsExactly(ReasonCode.RESTRICTED_NAME, ReasonCode.UNCERTAIN);
        assertThat(new PolicyDecision(Verdict.ALLOW, 1.0, List.of(), List.of(new EvidenceRef("RN-1")))
                        .claimedRestrictedNames())
                .containsExactly(new EvidenceRef("RN-1"));
        assertThatThrownBy(
                        () -> new PolicyInput(List.of(), new za.co.screenwise.core.vocab.Coverage(1, 1, 0), Set.of("")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("verifiedOwnerClaims must not contain a blank id");
    }
}
