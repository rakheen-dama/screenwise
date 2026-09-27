package za.co.screenwise.app.decision;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import za.co.screenwise.core.engine.EvidenceRef;
import za.co.screenwise.core.engine.ReasonCode;
import za.co.screenwise.core.engine.ScreeningRequest;
import za.co.screenwise.core.engine.ScreeningResult;
import za.co.screenwise.core.engine.Signal;
import za.co.screenwise.core.engine.SignalSource;
import za.co.screenwise.core.engine.TextType;
import za.co.screenwise.core.engine.Verdict;
import za.co.screenwise.core.engine.Versions;
import za.co.screenwise.core.taxonomy.Category;
import za.co.screenwise.core.taxonomy.Severity;

/** Synthetic decision records for tests. */
final class Decisions {

    static final Instant AT = Instant.parse("2026-09-25T10:15:30Z");

    private Decisions() {}

    /** Writer sizing with retries in milliseconds, so a test that retries stays fast. */
    static DecisionWriterProperties writerProperties(int queueCapacity, int batchSize) {
        return new DecisionWriterProperties(
                queueCapacity, batchSize, Duration.ofMillis(1), Duration.ofMillis(4), Duration.ofSeconds(2));
    }

    /** A REVIEW decision on unknown tokens, with no signals. */
    static DecisionRecord review(String clientId) {
        ScreeningResult result = new ScreeningResult(
                Verdict.REVIEW,
                0.0,
                List.of(),
                List.of(ReasonCode.UNCERTAIN),
                new Versions(3, "none", 1),
                "qwxv plonk");
        return new DecisionRecord(
                UUID.randomUUID(),
                clientId,
                new ScreeningRequest("qwxv plonk", TextType.GROUP_NAME, "default"),
                result,
                AT);
    }

    /** A BLOCK decision on a synthetic token with one lexicon signal covering its first word. */
    static DecisionRecord blocked(String clientId) {
        Signal signal = new Signal(
                SignalSource.LEXICON, Category.PROFANITY, Severity.HIGH, 1.0, new EvidenceRef("LEX-zz-0001", 0, 9));
        ScreeningResult result = new ScreeningResult(
                Verdict.BLOCK,
                1.0,
                List.of(signal),
                List.of(ReasonCode.CATEGORY_THRESHOLD),
                new Versions(3, "none", 1),
                "zzbadword society");
        return new DecisionRecord(
                UUID.randomUUID(),
                clientId,
                new ScreeningRequest("zzb4dw0rd society", TextType.GROUP_NAME, "default"),
                result,
                AT);
    }
}
