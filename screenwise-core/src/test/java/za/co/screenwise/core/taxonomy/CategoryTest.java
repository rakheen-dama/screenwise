package za.co.screenwise.core.taxonomy;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Arrays;
import org.junit.jupiter.api.Test;

class CategoryTest {

    @Test
    void namesMatchSection81InTableOrder() {
        assertThat(Arrays.stream(Category.values()).map(Enum::name))
                .containsExactly(
                        "PROFANITY",
                        "HATE_SPEECH",
                        "INSULT",
                        "HARASSMENT_OR_ABUSE",
                        "SEXUAL",
                        "VIOLENCE_OR_THREAT",
                        "GRAPHIC",
                        "INCITEMENT_POLITICAL",
                        "HARMFUL_ACCUSATION",
                        "CRIMINAL_AFFILIATION",
                        "SCAM_OR_IMPERSONATION",
                        "RESTRICTED_NAME");
    }

    @Test
    void onlyHateSpeechRequiresATargetGroup() {
        assertThat(Arrays.stream(Category.values()).filter(Category::requiresTargetGroup))
                .containsExactly(Category.HATE_SPEECH);
    }
}
