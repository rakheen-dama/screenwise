package za.co.screenwise.app.deepreview;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import za.co.screenwise.app.decision.DecisionFixture;
import za.co.screenwise.app.decision.DecisionRecord;
import za.co.screenwise.app.decision.DecisionResponse;
import za.co.screenwise.app.decision.DecisionVerdict;
import za.co.screenwise.app.decision.RecommendedAction;
import za.co.screenwise.app.platform.ApiProblem;
import za.co.screenwise.app.security.ClientId;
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

class DeepReviewServiceTest {

    private static final ClientId A = new ClientId("client-a");
    private static final ClientId B = new ClientId("client-b");

    private final DecisionFixture decisions = new DecisionFixture();
    private final FakeDeepReviewRepository reviews = new FakeDeepReviewRepository();
    private final RecordingProvider provider = new RecordingProvider();

    private DeepReviewService service(Optional<DeepReviewProvider> configured) {
        return new DeepReviewService(
                decisions.lookup(),
                reviews,
                configured,
                Clock.fixed(Instant.parse("2026-09-25T10:00:00Z"), ZoneOffset.UTC));
    }

    private final DeepReviewService service = service(Optional.of(provider));

    @Test
    void aDecisionNotYetStoredIs503AndNothingIsRecordedSoNoReviewCanPointAtAMissingDecision() {
        DecisionRecord decision = decisions.submitReview(A.value());

        assertThatThrownBy(() -> service.review(decision.id(), A))
                .isInstanceOfSatisfying(
                        ApiProblem.class,
                        problem -> assertThat(problem.status()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE));
        assertThat(provider.requests).isEmpty();
        assertThat(reviews.recorded).isEmpty();
    }

    @Test
    void theFakeProviderEscalatesAReviewDecisionAndItIsQueued() {
        DeepReviewService withFake = service(Optional.of(new FakeDeepReviewProvider()));
        DecisionRecord decision = decisions.submitReview(A.value());
        decisions.flush();

        DecisionResponse response = withFake.review(decision.id(), A);

        assertThat(response.decisionId()).isEqualTo(decision.id());
        assertThat(response.verdict()).isEqualTo(DecisionVerdict.ESCALATED);
        assertThat(response.recommendedAction()).isEqualTo(RecommendedAction.HUMAN_REVIEW);
        assertThat(response.rationale()).isEqualTo(FakeDeepReviewProvider.RATIONALE);
        assertThat(response.reasonCodes()).containsExactly(ReasonCode.UNCERTAIN);
        assertThat(reviews.recorded).singleElement().satisfies(review -> {
            assertThat(review.decisionId()).isEqualTo(decision.id());
            assertThat(review.clientId()).isEqualTo("client-a");
            assertThat(review.provider()).isEqualTo("fake");
            assertThat(review.model()).isEqualTo("fake-escalate-all");
            assertThat(review.outcome().verdict()).isEqualTo(DeepReviewOutcome.Verdict.ESCALATED);
        });
    }

    @Test
    void theProviderSeesTheDecisionWithItsText() {
        DecisionRecord decision = decisions.submitReview(A.value());
        decisions.flush();

        service.review(decision.id(), A);

        assertThat(provider.requests).singleElement().satisfies(request -> {
            assertThat(request.decision().id()).isEqualTo(decision.id());
            assertThat(request.decision().text().reveal())
                    .isEqualTo(decision.request().text());
        });
    }

    @Test
    void aConfidentProviderVerdictIsReturnedAndRecorded() {
        provider.next = new DeepReviewOutcome(DeepReviewOutcome.Verdict.ALLOW, "A place name.");
        DecisionRecord decision = decisions.submitReview(A.value());
        decisions.flush();

        DecisionResponse response = service.review(decision.id(), A);

        assertThat(response.verdict()).isEqualTo(DecisionVerdict.ALLOW);
        assertThat(response.recommendedAction()).isEqualTo(RecommendedAction.NONE);
        assertThat(reviews.recorded)
                .singleElement()
                .extracting(DeepReviewRecord::outcome)
                .isEqualTo(provider.next);
    }

    @Test
    void aStoredDecisionIsReviewedToo() {
        DecisionRecord decision = decisions.submitReview(A.value());
        decisions.flush();

        assertThat(service.review(decision.id(), A).verdict()).isEqualTo(DecisionVerdict.ESCALATED);
    }

    @Test
    void anUnknownOrAnotherClientsDecisionIs404AndNothingIsAsked() {
        DecisionRecord decision = decisions.submitReview(A.value());
        decisions.flush();

        assertProblem(() -> service.review(decision.id(), B), 404);
        assertProblem(() -> service.review(UUID.randomUUID(), A), 404);
        assertThat(provider.requests).isEmpty();
        assertThat(reviews.recorded).isEmpty();
    }

    @Test
    void aDecisionThatIsNotReviewIs409AndNothingIsAsked() {
        DecisionRecord blocked = decisions.submitBlocked(A.value());
        decisions.flush();

        assertProblem(() -> service.review(blocked.id(), A), 409);
        assertThat(provider.requests).isEmpty();
        assertThat(reviews.recorded).isEmpty();
    }

    @Test
    void aRestrictedNameHitNeverReachesTheProviderEvenUnderReview() {
        // The policy always blocks a restricted-name hit; this guards the rule if a profile ever did not.
        Signal restricted = new Signal(
                SignalSource.RESTRICTED_NAME,
                Category.RESTRICTED_NAME,
                Severity.SEVERE,
                1.0,
                new EvidenceRef("RN-zz-0001"));
        DecisionRecord decision = decisions.submit(
                A.value(),
                new ScreeningRequest("zzbrand club", TextType.GROUP_NAME, "default"),
                new ScreeningResult(
                        Verdict.REVIEW,
                        0.5,
                        List.of(restricted),
                        List.of(ReasonCode.UNCERTAIN),
                        new Versions(3, "none", 1),
                        "zzbrand club"));
        decisions.flush();

        assertProblem(() -> service.review(decision.id(), A), 409);
        assertThat(provider.requests).isEmpty();
    }

    @Test
    void aFailingProviderDegradesToEscalatedNeverAllow() {
        provider.fail = true;
        DecisionRecord decision = decisions.submitReview(A.value());
        decisions.flush();

        DecisionResponse response = service.review(decision.id(), A);

        assertThat(response.verdict()).isEqualTo(DecisionVerdict.ESCALATED);
        assertThat(response.rationale()).isEqualTo(DeepReviewService.UNAVAILABLE);
        assertThat(reviews.recorded).singleElement().satisfies(review -> {
            assertThat(review.provider()).isEqualTo("recording");
            assertThat(review.outcome().verdict()).isEqualTo(DeepReviewOutcome.Verdict.ESCALATED);
        });
    }

    @Test
    void noConfiguredProviderEscalatesToo() {
        DeepReviewService none = service(Optional.empty());
        DecisionRecord decision = decisions.submitReview(A.value());
        decisions.flush();

        DecisionResponse response = none.review(decision.id(), A);

        assertThat(response.verdict()).isEqualTo(DecisionVerdict.ESCALATED);
        assertThat(reviews.recorded).singleElement().satisfies(review -> {
            assertThat(review.provider()).isEqualTo("none");
            assertThat(review.model()).isEqualTo("none");
        });
    }

    @Test
    void aRetryReturnsTheStoredOutcomeWithoutAskingOrQueueingAgain() {
        DecisionRecord decision = decisions.submitReview(A.value());
        decisions.flush();
        DecisionResponse first = service.review(decision.id(), A);
        provider.next = new DeepReviewOutcome(DeepReviewOutcome.Verdict.BLOCK, "Changed its mind.");

        DecisionResponse second = service.review(decision.id(), A);

        assertThat(second).isEqualTo(first);
        assertThat(provider.requests).hasSize(1);
        assertThat(reviews.recorded).hasSize(1);
        assertThat(reviews.findClientIds).containsOnly("client-a");
    }

    @Test
    void whenAConcurrentCallStoredFirstItsOutcomeIsReturnedAndNothingIsStoredTwice() {
        DecisionRecord decision = decisions.submitReview(A.value());
        decisions.flush();
        DeepReviewOutcome theirs = new DeepReviewOutcome(DeepReviewOutcome.Verdict.BLOCK, "Stored first.");
        provider.next = new DeepReviewOutcome(DeepReviewOutcome.Verdict.ESCALATED, "Stored second.");
        // The other call commits between this call's find and its record.
        reviews.beforeRecord = () -> reviews.recorded.add(
                new DeepReviewRecord(UUID.randomUUID(), decision.id(), A.value(), "fake", "fake-1", theirs, 1));

        DecisionResponse response = service.review(decision.id(), A);

        assertThat(response.verdict()).isEqualTo(DecisionVerdict.BLOCK);
        assertThat(response.rationale()).isEqualTo("Stored first.");
        assertThat(reviews.recorded)
                .singleElement()
                .extracting(DeepReviewRecord::outcome)
                .isEqualTo(theirs);
    }

    @Test
    void aDecisionWhoseTextWasHashedAfterRetentionIs409AndNothingIsAsked() {
        DecisionRecord decision = decisions.submitReview(A.value());
        decisions.flush();
        decisions.hashText(decision.id());

        assertProblem(() -> service.review(decision.id(), A), 409);
        assertThat(provider.requests).isEmpty();
        assertThat(reviews.recorded).isEmpty();
    }

    @Test
    void latencyIsMeasuredWithTheClock() {
        TickingClock clock = new TickingClock(Duration.ofMillis(120));
        DeepReviewService timed = new DeepReviewService(decisions.lookup(), reviews, Optional.of(provider), clock);
        DecisionRecord decision = decisions.submitReview(A.value());
        decisions.flush();

        timed.review(decision.id(), A);

        assertThat(reviews.recorded)
                .singleElement()
                .extracting(DeepReviewRecord::latencyMillis)
                .isEqualTo(120);
    }

    private static void assertProblem(Runnable call, int status) {
        assertThatThrownBy(call::run)
                .isInstanceOfSatisfying(
                        ApiProblem.class,
                        problem -> assertThat(problem.status().value()).isEqualTo(status));
    }

    private static final class RecordingProvider implements DeepReviewProvider {

        final List<DeepReviewRequest> requests = new java.util.ArrayList<>();
        DeepReviewOutcome next = new DeepReviewOutcome(DeepReviewOutcome.Verdict.ESCALATED, "Unsure.");
        boolean fail;

        @Override
        public String name() {
            return "recording";
        }

        @Override
        public String model() {
            return "recording-1";
        }

        @Override
        public DeepReviewOutcome review(DeepReviewRequest request) {
            requests.add(request);
            if (fail) {
                throw new IllegalStateException("timed out reviewing zzbadword");
            }
            return next;
        }
    }

    /** Each read advances by a fixed step. */
    private static final class TickingClock extends Clock {

        private final Duration step;
        private final AtomicInteger reads = new AtomicInteger();

        TickingClock(Duration step) {
            this.step = step;
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return Instant.EPOCH.plus(step.multipliedBy(reads.getAndIncrement()));
        }
    }
}
