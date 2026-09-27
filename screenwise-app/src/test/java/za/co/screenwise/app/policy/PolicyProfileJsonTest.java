package za.co.screenwise.app.policy;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Objects;
import java.util.Set;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;
import za.co.screenwise.core.policy.PolicyProfile;
import za.co.screenwise.core.policy.SeverityThresholds;
import za.co.screenwise.core.policy.Thresholds;
import za.co.screenwise.core.policy.Uncertainty;
import za.co.screenwise.core.taxonomy.Category;
import za.co.screenwise.core.taxonomy.Severity;

class PolicyProfileJsonTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    // Stands in for any stored value; no failure message may repeat it.
    private static final String VALUE = "zzsecretvalue";

    /** The stored form of {@code profile}, written independently of the parser under test. */
    static ObjectNode json(PolicyProfile profile) {
        ObjectNode root = JSON.createObjectNode();
        ObjectNode thresholds = root.putObject("thresholds");
        profile.rules().forEach((category, bySeverity) -> {
            ObjectNode severities = thresholds.putObject(category.name());
            bySeverity
                    .bySeverity()
                    .forEach((severity, pair) -> severities
                            .putObject(severity.name())
                            .put("review", pair.review())
                            .put("block", pair.block()));
        });
        root.putObject("uncertainty")
                .put("minimumCoverage", profile.uncertainty().minimumCoverage())
                .put("modelConfidence", profile.uncertainty().modelConfidence());
        ArrayNode owners = root.putArray("verifiedOwners");
        profile.verifiedOwners().stream().sorted().forEach(owners::add);
        return root;
    }

    private static PolicyProfile parse(ObjectNode rules) {
        return PolicyProfileJson.parse("default", 2, rules.toString());
    }

    private static ObjectNode defaultJson() {
        return json(PolicyProfile.defaultProfile());
    }

    private static void assertFails(Consumer<ObjectNode> change, String message) {
        ObjectNode rules = defaultJson();
        change.accept(rules);
        assertThatThrownBy(() -> parse(rules))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("policy_profile default version 2: " + message)
                .satisfies(e -> assertThat(e.getMessage()).doesNotContain(VALUE));
    }

    private static Thresholds at(PolicyProfile profile, Category category, Severity severity) {
        return Objects.requireNonNull(profile.rules().get(category)).at(severity);
    }

    private static ObjectNode low(ObjectNode rules) {
        return (ObjectNode) rules.get("thresholds").get("PROFANITY").get("LOW");
    }

    @Test
    void theBuiltInProfilesReadBackUnchanged() {
        for (PolicyProfile builtIn : PolicyProfile.builtIn()) {
            PolicyProfile read =
                    PolicyProfileJson.parse(builtIn.name(), 1, json(builtIn).toString());

            assertThat(read).isEqualTo(builtIn);
        }
    }

    @Test
    void everyFieldIsRead() {
        PolicyProfile.Builder builder = PolicyProfile.builder("custom", 7).uncertainty(new Uncertainty(0.3, 0.7));
        double step = 0.0;
        for (Category category : Category.values()) {
            if (category != Category.RESTRICTED_NAME) {
                step += 0.01;
                builder.rule(
                        category,
                        SeverityThresholds.of(
                                Thresholds.of(step, 0.9),
                                Thresholds.of(step + 0.1, 0.91),
                                Thresholds.of(step + 0.2, 0.92),
                                Thresholds.of(step + 0.3, 0.93)));
            }
        }
        PolicyProfile profile =
                builder.verifiedOwners(Set.of("RN-zz-0001", "RN-zz-0002")).build();

        PolicyProfile read = PolicyProfileJson.parse("custom", 7, json(profile).toString());

        assertThat(read).isEqualTo(profile);
        assertThat(read.name()).isEqualTo("custom");
        assertThat(read.version()).isEqualTo(7);
        assertThat(at(read, Category.SCAM_OR_IMPERSONATION, Severity.SEVERE))
                .isEqualTo(Thresholds.of(step + 0.3, 0.93));
        assertThat(read.uncertainty()).isEqualTo(new Uncertainty(0.3, 0.7));
        assertThat(read.verifiedOwners()).containsExactlyInAnyOrder("RN-zz-0001", "RN-zz-0002");
    }

    @Test
    void integerNumbersAreThresholds() {
        ObjectNode rules = defaultJson();
        low(rules).put("review", 0).put("block", 1);

        assertThat(at(parse(rules), Category.PROFANITY, Severity.LOW)).isEqualTo(Thresholds.of(0.0, 1.0));
    }

    @Test
    void textThatIsNotJsonFailsWithoutRepeatingIt() {
        assertThatThrownBy(() -> PolicyProfileJson.parse("default", 2, "{\"thresholds\": " + VALUE))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("policy_profile default version 2: rules is not valid JSON")
                .hasNoCause();
    }

    @Test
    void duplicateKeysAreNotValidJson() {
        String rules = defaultJson().toString().replaceFirst("\\{", "{\"verifiedOwners\": [],");

        assertThatThrownBy(() -> PolicyProfileJson.parse("default", 2, rules))
                .hasMessage("policy_profile default version 2: rules is not valid JSON");
    }

    @Test
    void theRulesMustBeAnObject() {
        assertThatThrownBy(() -> PolicyProfileJson.parse("default", 2, "[\"" + VALUE + "\"]"))
                .hasMessage("policy_profile default version 2: rules must be an object");
    }

    @Test
    void everyTopLevelFieldIsRequired() {
        assertFails(rules -> rules.remove("thresholds"), "rules.thresholds is missing");
        assertFails(rules -> rules.remove("uncertainty"), "rules.uncertainty is missing");
        assertFails(rules -> rules.remove("verifiedOwners"), "rules.verifiedOwners is missing");
    }

    @Test
    void unknownFieldsAreRefused() {
        assertFails(rules -> rules.put("thresholdz", VALUE), "rules.thresholdz is not a known field");
        assertFails(
                rules -> ((ObjectNode) rules.get("uncertainty")).put("minimumCoverag", 0.5),
                "rules.uncertainty.minimumCoverag is not a known field");
        assertFails(
                rules -> low(rules).put("reveiw", 0.5), "rules.thresholds.PROFANITY.LOW.reveiw is not a known field");
    }

    @Test
    void thresholdsNameCategoriesAndSeverities() {
        assertFails(rules -> rules.put("thresholds", VALUE), "rules.thresholds must be an object");
        assertFails(
                rules -> ((ObjectNode) rules.get("thresholds")).putObject("PROFANTY"),
                "rules.thresholds.PROFANTY is not a category");
        assertFails(
                rules -> ((ObjectNode) rules.get("thresholds")).put("INSULT", VALUE),
                "rules.thresholds.INSULT must be an object");
        assertFails(
                rules -> ((ObjectNode) rules.get("thresholds").get("PROFANITY")).putObject("MILD"),
                "rules.thresholds.PROFANITY.MILD is not a severity");
        assertFails(
                rules -> ((ObjectNode) rules.get("thresholds").get("PROFANITY")).put("LOW", VALUE),
                "rules.thresholds.PROFANITY.LOW must be an object");
    }

    @Test
    void theCoreModelsRulesApplyWithTheirPath() {
        assertFails(
                rules -> ((ObjectNode) rules.get("thresholds")).remove("INSULT"),
                "rules: thresholds for category INSULT are missing");
        assertFails(
                rules -> ((ObjectNode) rules.get("thresholds"))
                        .set("RESTRICTED_NAME", rules.get("thresholds").get("PROFANITY")),
                "rules: category RESTRICTED_NAME takes no thresholds: rule 1 decides restricted names");
        assertFails(
                rules -> ((ObjectNode) rules.get("thresholds").get("PROFANITY")).remove("HIGH"),
                "rules.thresholds.PROFANITY: thresholds for severity HIGH are missing");
        assertFails(
                rules -> ((ObjectNode) rules.get("thresholds").get("PROFANITY")).set("NONE", low(rules)),
                "rules.thresholds.PROFANITY: severity NONE takes no thresholds");
        assertFails(
                rules -> low(rules).put("review", 0.9).put("block", 0.8),
                "rules.thresholds.PROFANITY.LOW: review must not be above block");
        assertFails(rules -> low(rules).put("block", 1.5), "rules.thresholds.PROFANITY.LOW: block must be in [0, 1]");
        assertFails(
                rules -> ((ObjectNode) rules.get("uncertainty")).put("minimumCoverage", -0.1),
                "rules.uncertainty: minimumCoverage must be in [0, 1]");
        assertFails(
                rules -> ((ArrayNode) rules.get("verifiedOwners")).add(" "),
                "rules: verifiedOwners must not contain a blank id");
    }

    @Test
    void thresholdsAreNumbers() {
        assertFails(rules -> low(rules).remove("review"), "rules.thresholds.PROFANITY.LOW.review is missing");
        assertFails(rules -> low(rules).put("review", VALUE), "rules.thresholds.PROFANITY.LOW.review must be a number");
        assertFails(rules -> low(rules).put("block", "0.8"), "rules.thresholds.PROFANITY.LOW.block must be a number");
        assertFails(rules -> low(rules).putNull("block"), "rules.thresholds.PROFANITY.LOW.block must be a number");
    }

    @Test
    void uncertaintyIsTwoNumbers() {
        assertFails(rules -> rules.put("uncertainty", 0.6), "rules.uncertainty must be an object");
        assertFails(
                rules -> ((ObjectNode) rules.get("uncertainty")).remove("modelConfidence"),
                "rules.uncertainty.modelConfidence is missing");
        assertFails(
                rules -> ((ObjectNode) rules.get("uncertainty")).put("modelConfidence", VALUE),
                "rules.uncertainty.modelConfidence must be a number");
    }

    @Test
    void verifiedOwnersAreAnArrayOfIds() {
        assertFails(rules -> rules.put("verifiedOwners", VALUE), "rules.verifiedOwners must be an array of strings");
        assertFails(
                rules -> ((ArrayNode) rules.get("verifiedOwners")).add(7),
                "rules.verifiedOwners must be an array of strings");
    }

    @Test
    void aBlankNameFailsNamingTheRow() {
        assertThatThrownBy(() -> PolicyProfileJson.parse(" ", 1, defaultJson().toString()))
                .hasMessage("policy_profile   version 1: rules: name must not be blank");
    }
}
