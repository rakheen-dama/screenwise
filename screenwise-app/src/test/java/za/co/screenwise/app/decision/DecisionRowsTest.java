package za.co.screenwise.app.decision;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

class DecisionRowsTest {

    @Test
    void theDecisionRowCarriesTheClientIdTheRecordWasMadeFor() {
        DecisionRecord decision = Decisions.blocked("client-b");

        Map<String, @Nullable Object> row = DecisionRows.decision(decision);

        assertThat(row).containsEntry("clientId", "client-b");
    }

    @Test
    void everySignalRowCarriesTheClientIdToo() {
        DecisionRecord decision = Decisions.blocked("client-b");

        assertThat(DecisionRows.signals(decision))
                .allSatisfy(row -> assertThat(row).containsEntry("clientId", "client-b"));
    }

    @Test
    void theDecisionRowHoldsEveryColumnFromTheRecord() {
        DecisionRecord decision = Decisions.blocked("client-a");

        Map<String, @Nullable Object> row = DecisionRows.decision(decision);

        assertThat(row)
                .containsEntry("id", decision.id())
                .containsEntry("textType", "GROUP_NAME")
                .containsEntry("policyProfile", "default")
                .containsEntry("originalText", "zzb4dw0rd society")
                .containsEntry("normalisedText", "zzbadword society")
                .containsEntry("verdict", "BLOCK")
                .containsEntry("confidence", 1.0)
                .containsEntry("lexiconVersion", 3L)
                .containsEntry("modelVersion", "none")
                .containsEntry("policyVersion", 1L)
                .containsEntry("createdAt", OffsetDateTime.ofInstant(Decisions.AT, ZoneOffset.UTC));
        assertThat((String[]) row.get("reasonCodes")).containsExactly("CATEGORY_THRESHOLD");
    }

    @Test
    void oneSignalRowPerSignalKeyedByTheDecisionId() {
        DecisionRecord decision = Decisions.blocked("client-a");

        List<Map<String, @Nullable Object>> rows = DecisionRows.signals(decision);

        assertThat(rows)
                .singleElement()
                .satisfies(row -> assertThat(row)
                        .containsEntry("decisionId", decision.id())
                        .containsEntry("source", "LEXICON")
                        .containsEntry("category", "PROFANITY")
                        .containsEntry("targetGroup", null)
                        .containsEntry("severity", "HIGH")
                        .containsEntry("score", 1.0)
                        .containsEntry("evidenceRef", "LEX-zz-0001"));
    }

    @Test
    void theRecordNeverPrintsTheScreenedText() {
        DecisionRecord decision = Decisions.blocked("client-a");

        assertThat(decision.toString()).doesNotContain("zzb4dw0rd").doesNotContain("zzbadword");
    }
}
