package za.co.screenwise.app.decision;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import za.co.screenwise.core.engine.EvidenceRef;
import za.co.screenwise.core.engine.ReasonCode;
import za.co.screenwise.core.engine.ScreeningResult;
import za.co.screenwise.core.engine.Signal;
import za.co.screenwise.core.engine.SignalSource;
import za.co.screenwise.core.engine.Verdict;
import za.co.screenwise.core.engine.Versions;
import za.co.screenwise.core.taxonomy.Category;
import za.co.screenwise.core.taxonomy.Severity;
import za.co.screenwise.core.taxonomy.TargetGroup;

class DecisionRowsTest {

    private static final OffsetDateTime CREATED = OffsetDateTime.ofInstant(Decisions.AT, ZoneOffset.UTC);

    @Test
    void aStageRowReadsBackAsTheVerdictItsTableHolds() {
        UUID id = UUID.randomUUID();
        var row = new DecisionRows.StageRow("ESCALATED", "Sent on.", CREATED);

        assertThat(DecisionRows.stage(id, "deep_review", row))
                .isEqualTo(new StageVerdict(DecisionVerdict.ESCALATED, "Sent on.", Decisions.AT));
    }

    @Test
    void anUnknownStageVerdictFailsNamingTheDecisionAndTableNotTheValue() {
        UUID id = UUID.randomUUID();
        var row = new DecisionRows.StageRow("ZZBADWORD", null, CREATED);

        assertThatIllegalStateException()
                .isThrownBy(() -> DecisionRows.stage(id, "human_review", row))
                .withMessage("decision " + id + ": human_review.verdict is not a known DecisionVerdict");
    }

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
                        .containsEntry("evidenceRef", "LEX-zz-0001")
                        .containsEntry("evidenceStart", 0)
                        .containsEntry("evidenceEnd", 9));
    }

    @Test
    void evidenceWithoutASpanStoresAndReadsBackWithoutOne() {
        Signal model = new Signal(SignalSource.MODEL, Category.INSULT, Severity.LOW, 0.3, new EvidenceRef("model-1"));
        DecisionRecord blocked = Decisions.blocked("client-a");
        DecisionRecord decision = new DecisionRecord(
                blocked.id(),
                "client-a",
                blocked.request(),
                new ScreeningResult(
                        Verdict.REVIEW,
                        0.0,
                        List.of(model),
                        List.of(ReasonCode.CATEGORY_THRESHOLD),
                        new Versions(3, "none", 1),
                        "zzbadword society"),
                Decisions.AT);

        assertThat(DecisionRows.signals(decision))
                .singleElement()
                .satisfies(row ->
                        assertThat(row).containsEntry("evidenceStart", null).containsEntry("evidenceEnd", null));
        var signal = new DecisionRows.SignalRow("MODEL", "INSULT", null, "LOW", 0.3, "model-1", null, null, null);
        assertThat(DecisionRows.stored(row(UUID.randomUUID()), List.of(signal)).signals())
                .containsExactly(model);
    }

    @Test
    void aStoredSpanWithOneEndMissingFailsNamingTheDecisionNotTheValue() {
        UUID id = UUID.randomUUID();
        var signal =
                new DecisionRows.SignalRow("LEXICON", "PROFANITY", null, "HIGH", 1.0, "LEX-zz-0001", 4, null, null);

        assertThatIllegalStateException()
                .isThrownBy(() -> DecisionRows.stored(row(id), List.of(signal)))
                .withMessage("decision " + id + ": decision_signal.evidence has half a span");
    }

    @Test
    void aFuzzySignalStoresAndReadsBackItsDistance() {
        Signal fuzzy = new Signal(
                SignalSource.LEXICON_FUZZY,
                Category.HATE_SPEECH,
                Optional.of(TargetGroup.RACE),
                Severity.SEVERE,
                0.75,
                new EvidenceRef("LEX-zz-0002", 0, 14, 1));
        DecisionRecord blocked = Decisions.blocked("client-a");
        DecisionRecord decision = new DecisionRecord(
                blocked.id(),
                "client-a",
                blocked.request(),
                new ScreeningResult(
                        Verdict.BLOCK,
                        0.75,
                        List.of(fuzzy),
                        List.of(ReasonCode.LEXICON_SEVERE),
                        new Versions(3, "none", 1),
                        "zzslurlongtirm"),
                Decisions.AT);

        assertThat(DecisionRows.signals(decision))
                .singleElement()
                .satisfies(row ->
                        assertThat(row).containsEntry("source", "LEXICON_FUZZY").containsEntry("evidenceDistance", 1));
        var signal = new DecisionRows.SignalRow(
                "LEXICON_FUZZY", "HATE_SPEECH", "RACE", "SEVERE", 0.75, "LEX-zz-0002", 0, 14, 1);
        assertThat(DecisionRows.stored(row(UUID.randomUUID()), List.of(signal)).signals())
                .containsExactly(fuzzy);
    }

    @Test
    void aNearMissOnABenignWordReadsBackItsDistance() {
        var signal = new DecisionRows.SignalRow(
                "LEXICON_FUZZY_BENIGN", "PROFANITY", null, "SEVERE", 0.75, "LEX-all-0001", 0, 12, 1);

        assertThat(DecisionRows.stored(row(UUID.randomUUID()), List.of(signal)).signals())
                .containsExactly(new Signal(
                        SignalSource.LEXICON_FUZZY_BENIGN,
                        Category.PROFANITY,
                        Severity.SEVERE,
                        0.75,
                        new EvidenceRef("LEX-all-0001", 0, 12, 1)));
    }

    @Test
    void anExactSignalStoresNoDistance() {
        assertThat(DecisionRows.signals(Decisions.blocked("client-a")))
                .singleElement()
                .satisfies(row -> assertThat(row).containsEntry("evidenceDistance", null));
    }

    @Test
    void aStoredDistanceWithoutASpanFailsNamingTheDecisionNotTheValue() {
        UUID id = UUID.randomUUID();
        var signal = new DecisionRows.SignalRow(
                "LEXICON_FUZZY", "HATE_SPEECH", "RACE", "SEVERE", 0.75, "LEX-zz-0002", null, null, 1);

        assertThatIllegalStateException()
                .isThrownBy(() -> DecisionRows.stored(row(id), List.of(signal)))
                .withMessage("decision " + id + ": decision_signal.evidence has a distance without a span");
    }

    @ParameterizedTest
    @CsvSource({
        "LEXICON_FUZZY, 0",
        "LEXICON_FUZZY, 3",
        "LEXICON_FUZZY_BENIGN, 0",
        "LEXICON_FUZZY_BENIGN, 3",
        "LEXICON, 1"
    })
    void aStoredDistanceOutOfRangeOrOnAnExactSignalFailsNamingTheDecision(String source, int distance) {
        UUID id = UUID.randomUUID();
        var signal = new DecisionRows.SignalRow(
                source, "HATE_SPEECH", "RACE", "SEVERE", 0.75, "LEX-zz-0002", 0, 14, distance);

        assertThatIllegalStateException()
                .isThrownBy(() -> DecisionRows.stored(row(id), List.of(signal)))
                .withMessage("decision " + id + ": decision_signal.evidence has a distance that no fuzzy match gives");
    }

    private static DecisionRows.DecisionRow row(UUID id) {
        return new DecisionRows.DecisionRow(id, "client-a", "x", "BLOCK", 1.0, "", 3, "none", 1, CREATED, false);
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
                CREATED,
                false);
        var signal = new DecisionRows.SignalRow("LEXICON", "PROFANITY", null, "HIGH", 1.0, "LEX-zz-0001", 0, 9, null);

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
                CREATED,
                false);
        var signal =
                new DecisionRows.SignalRow("LEXICON", "HATE_SPEECH", "RACE", "SEVERE", 1.0, "LEX-zz-0002", 0, 1, null);

        StoredDecision stored = DecisionRows.stored(row, List.of(signal));

        assertThat(stored.reasonCodes()).containsExactly(ReasonCode.RESTRICTED_NAME, ReasonCode.CATEGORY_THRESHOLD);
        assertThat(stored.signals().getFirst().targetGroup()).contains(TargetGroup.RACE);
    }

    @Test
    void aRowWhoseTextWasHashedSaysSo() {
        var row = new DecisionRows.DecisionRow(
                UUID.randomUUID(),
                "client-a",
                "hmac-sha256:00",
                "REVIEW",
                0.0,
                "UNCERTAIN",
                3,
                "none",
                1,
                CREATED,
                true);

        assertThat(DecisionRows.stored(row, List.of()).textHashed()).isTrue();
    }

    @Test
    void anAllowWithoutReasonCodesReadsAsAnEmptyList() {
        var row = new DecisionRows.DecisionRow(
                UUID.randomUUID(), "client-a", "x", "ALLOW", 0.9, "", 3, "none", 1, CREATED, false);

        assertThat(DecisionRows.stored(row, List.of()).reasonCodes()).isEmpty();
    }

    @Test
    void anUnknownStoredConstantFailsNamingTheDecisionAndColumnNotTheValue() {
        UUID id = UUID.randomUUID();
        var row = new DecisionRows.DecisionRow(id, "client-a", "x", "ZZBADWORD", 1.0, "", 3, "none", 1, CREATED, false);
        var signal = new DecisionRows.SignalRow("LEXICON", "ZZSLUR", null, "HIGH", 1.0, "LEX-zz-0001", 0, 1, null);
        var goodRow = new DecisionRows.DecisionRow(id, "client-a", "x", "ALLOW", 1.0, "", 3, "none", 1, CREATED, false);

        assertThatIllegalStateException()
                .isThrownBy(() -> DecisionRows.stored(row, List.of()))
                .withMessage("decision " + id + ": verdict is not a known Verdict");
        assertThatIllegalStateException()
                .isThrownBy(() -> DecisionRows.stored(goodRow, List.of(signal)))
                .withMessage("decision " + id + ": decision_signal.category is not a known Category");
    }
}
