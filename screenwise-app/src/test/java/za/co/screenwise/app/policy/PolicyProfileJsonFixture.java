package za.co.screenwise.app.policy;

import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;
import za.co.screenwise.core.policy.PolicyProfile;

/** Writes a profile in its stored form, independently of the parser the tests exercise. */
public final class PolicyProfileJsonFixture {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private PolicyProfileJsonFixture() {}

    /** The {@code rules} column for {@code profile}, as a tree the caller may change. */
    public static ObjectNode json(PolicyProfile profile) {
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
}
