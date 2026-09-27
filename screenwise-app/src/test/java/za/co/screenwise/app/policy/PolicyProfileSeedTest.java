package za.co.screenwise.app.policy;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import za.co.screenwise.core.policy.PolicyProfile;

/** The profiles the migration seeds are the core's built-in ones, so data and code start in step. */
class PolicyProfileSeedTest {

    private static final Path SEED =
            Path.of("src/main/resources/db/migration/V202609271100__policy_profiles_as_data.sql");
    private static final Pattern ROW =
            Pattern.compile("\\('(\\w+)', (\\d+), \\$json\\$(.*?)\\$json\\$, 'ACTIVE'\\)", Pattern.DOTALL);

    @Test
    void theSeededProfilesAreTheBuiltInOnes() throws IOException {
        Matcher row = ROW.matcher(Files.readString(SEED, StandardCharsets.UTF_8));
        List<PolicyProfile> seeded = new ArrayList<>();
        while (row.find()) {
            seeded.add(PolicyProfileJson.parse(row.group(1), Long.parseLong(row.group(2)), row.group(3)));
        }

        assertThat(seeded).containsExactlyElementsOf(PolicyProfile.builtIn());
    }
}
