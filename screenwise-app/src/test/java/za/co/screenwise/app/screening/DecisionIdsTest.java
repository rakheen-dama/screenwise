package za.co.screenwise.app.screening;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import za.co.screenwise.core.engine.ScreeningRequest;
import za.co.screenwise.core.engine.ScreeningResult;
import za.co.screenwise.core.engine.TextType;
import za.co.screenwise.core.engine.Verdict;
import za.co.screenwise.core.engine.Versions;

class DecisionIdsTest {

    private static final ScreeningRequest REQUEST = new ScreeningRequest("Zz Club", TextType.GROUP_NAME, "default");

    private static ScreeningResult result(String normalised, Versions versions) {
        return new ScreeningResult(Verdict.ALLOW, 1.0, List.of(), List.of(), versions, normalised);
    }

    private static final ScreeningResult RESULT = result("zz club", new Versions(3, "none", 1));

    private static UUID id(String client, String ref, ScreeningRequest request, ScreeningResult result) {
        return DecisionIds.derived(client, ref, request, result);
    }

    @Test
    void theSameInputsGiveTheSameVersion8Id() {
        UUID id = id("client-a", "grp-1", REQUEST, RESULT);

        assertThat(id("client-a", "grp-1", REQUEST, RESULT)).isEqualTo(id);
        assertThat(id.version()).isEqualTo(8);
        assertThat(id.variant()).isEqualTo(2);
    }

    @Test
    void theOriginalSpellingDoesNotMatterOnlyTheNormalisedText() {
        var otherSpelling = new ScreeningRequest("ZZ  club", TextType.GROUP_NAME, "default");

        assertThat(id("client-a", "grp-1", otherSpelling, RESULT)).isEqualTo(id("client-a", "grp-1", REQUEST, RESULT));
    }

    @Test
    void everyInputThatDecidesTheAnswerChangesTheId() {
        UUID id = id("client-a", "grp-1", REQUEST, RESULT);

        assertThat(List.of(
                        id("client-b", "grp-1", REQUEST, RESULT),
                        id("client-a", "grp-2", REQUEST, RESULT),
                        id("client-a", "grp-1", REQUEST, result("zz clubs", RESULT.versions())),
                        id("client-a", "grp-1", REQUEST, result("zz club", new Versions(4, "none", 1))),
                        id("client-a", "grp-1", REQUEST, result("zz club", new Versions(3, "m-2", 1))),
                        id("client-a", "grp-1", REQUEST, result("zz club", new Versions(3, "none", 2))),
                        id("client-a", "grp-1", new ScreeningRequest("Zz Club", TextType.GROUP_NAME, "strict"), RESULT),
                        id(
                                "client-a",
                                "grp-1",
                                new ScreeningRequest(
                                        "Zz Club",
                                        TextType.GROUP_NAME,
                                        Optional.of(Locale.forLanguageTag("zu")),
                                        "default"),
                                RESULT),
                        id(
                                "client-a",
                                "grp-1",
                                new ScreeningRequest(
                                        "Zz Club", TextType.GROUP_NAME, Optional.empty(), "default", Set.of("RN-0001")),
                                RESULT)))
                .doesNotContain(id)
                .doesNotHaveDuplicates();
    }

    @Test
    void partsAreDelimitedSoShiftingCharactersBetweenThemChangesTheId() {
        assertThat(id("client-a", "bgrp-1", REQUEST, RESULT)).isNotEqualTo(id("client-ab", "grp-1", REQUEST, RESULT));
    }

    @Test
    void claimsCountAsASetWhateverTheirOrder() {
        var ab = new ScreeningRequest(
                "Zz Club", TextType.GROUP_NAME, Optional.empty(), "default", Set.of("RN-1", "RN-2"));
        var ba = new ScreeningRequest(
                "Zz Club", TextType.GROUP_NAME, Optional.empty(), "default", Set.of("RN-2", "RN-1"));

        assertThat(id("client-a", "grp-1", ab, RESULT)).isEqualTo(id("client-a", "grp-1", ba, RESULT));
    }
}
