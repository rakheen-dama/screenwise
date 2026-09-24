package za.co.screenwise.core.taxonomy;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Arrays;
import org.junit.jupiter.api.Test;

class TargetGroupTest {

    @Test
    void namesMatchSection82InTableOrder() {
        assertThat(Arrays.stream(TargetGroup.values()).map(Enum::name))
                .containsExactly(
                        "RACE",
                        "NATIONALITY",
                        "ETHNICITY",
                        "RELIGION",
                        "SEXUAL_ORIENTATION_GENDER_IDENTITY",
                        "GENDER",
                        "DISABILITY",
                        "ALBINISM",
                        "HIV_STATUS");
    }
}
