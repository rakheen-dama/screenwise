package za.co.screenwise.app.decision;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import za.co.screenwise.core.engine.ReasonCode;
import za.co.screenwise.core.taxonomy.TargetGroup;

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
    void oneSignalRowPerSignalKeyedByTheDecisionIdAndItsCreationTime() {
        DecisionRecord decision = Decisions.blocked("client-a");

        List<Map<String, @Nullable Object>> rows = DecisionRows.signals(decision);

        assertThat(rows)
                .singleElement()
                .satisfies(row -> assertThat(row)
                        .containsEntry("decisionId", decision.id())
                        .containsEntry("decisionCreatedAt", OffsetDateTime.ofInstant(Decisions.AT, ZoneOffset.UTC))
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

    @Test
    void aStoredRowReadsBackAsTheDecisionThatWasWritten() {
        DecisionRecord decision = Decisions.blocked("client-a");
        var row = new DecisionRows.DecisionRow(
                decision.id(),
                "client-a",
                "zzb4dw0rd society",
                "BLOCK",
                1.0,
                "CATEGORY_THRESHOLD",
                3,
                "none",
                1,
                false);
        var signal = new DecisionRows.SignalRow("LEXICON", "PROFANITY", null, "HIGH", 1.0, "LEX-zz-0001");

        assertThat(DecisionRows.stored(row, List.of(signal))).isEqualTo(StoredDecision.of(decision));
    }

    @Test
    void storedReasonCodesAndTargetGroupsAreParsed() {
        var row = new DecisionRows.DecisionRow(
                UUID.randomUUID(),
                "client-a",
                "x",
                "BLOCK",
                1.0,
                "RESTRICTED_NAME,CATEGORY_THRESHOLD",
                3,
                "none",
                1,
                false);
        var signal = new DecisionRows.SignalRow("LEXICON", "HATE_SPEECH", "RACE", "SEVERE", 1.0, "LEX-zz-0002");

        StoredDecision stored = DecisionRows.stored(row, List.of(signal));

        assertThat(stored.reasonCodes()).containsExactly(ReasonCode.RESTRICTED_NAME, ReasonCode.CATEGORY_THRESHOLD);
        assertThat(stored.signals().getFirst().targetGroup()).contains(TargetGroup.RACE);
    }

    @Test
    void aRowWhoseTextWasHashedSaysSo() {
        var row = new DecisionRows.DecisionRow(
                UUID.randomUUID(), "client-a", "hmac-sha256:00", "REVIEW", 0.0, "UNCERTAIN", 3, "none", 1, true);

        assertThat(DecisionRows.stored(row, List.of()).textHashed()).isTrue();
    }

    @Test
    void anAllowWithoutReasonCodesReadsAsAnEmptyList() {
        var row =
                new DecisionRows.DecisionRow(UUID.randomUUID(), "client-a", "x", "ALLOW", 0.9, "", 3, "none", 1, false);

        assertThat(DecisionRows.stored(row, List.of()).reasonCodes()).isEmpty();
    }

    @Test
    void anUnknownStoredConstantFailsNamingTheDecisionAndColumnNotTheValue() {
        UUID id = UUID.randomUUID();
        var row = new DecisionRows.DecisionRow(id, "client-a", "x", "ZZBADWORD", 1.0, "", 3, "none", 1, false);
        var signal = new DecisionRows.SignalRow("LEXICON", "ZZSLUR", null, "HIGH", 1.0, "LEX-zz-0001");
        var goodRow = new DecisionRows.DecisionRow(id, "client-a", "x", "ALLOW", 1.0, "", 3, "none", 1, false);

        assertThatIllegalStateException()
                .isThrownBy(() -> DecisionRows.stored(row, List.of()))
                .withMessage("decision " + id + ": verdict is not a known Verdict");
        assertThatIllegalStateException()
                .isThrownBy(() -> DecisionRows.stored(goodRow, List.of(signal)))
                .withMessage("decision " + id + ": decision_signal.category is not a known Category");
    }
}
