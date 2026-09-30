package za.co.screenwise.app.decision;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Clock;
import java.time.Duration;
import java.time.ZoneOffset;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import za.co.screenwise.app.platform.ApiProblem;
import za.co.screenwise.app.platform.Redacted;
import za.co.screenwise.app.security.ClientId;

class AppealServiceTest {

    private static final ClientId A = new ClientId("client-a");
    private static final ClientId B = new ClientId("client-b");

    private final FakeDecisionRepository repository = new FakeDecisionRepository();
    private final DecisionWriter writer = new DecisionWriter(
            repository,
            Decisions.writerProperties(10, 10),
            new SimpleMeterRegistry(),
            Clock.fixed(Decisions.AT, ZoneOffset.UTC));
    private final FakeAppealStore store = new FakeAppealStore();
    private final AppealService appeals =
            new AppealService(new DecisionLookup(writer, repository, Duration.ofMillis(10)), store);

    private DecisionRecord stored(DecisionRecord decision) {
        writer.submit(decision);
        writer.drainOnce();
        return decision;
    }

    private static AppealRequestBody because(String reason) {
        return new AppealRequestBody(Redacted.of(reason));
    }

    @Test
    void anAppealQueuesTheClientsDecisionWithItsReason() {
        DecisionRecord decision = stored(Decisions.blocked(A.value()));

        AppealResponse response = appeals.appeal(decision.id(), A, because("Named after the river."));

        assertThat(response.decisionId()).isEqualTo(decision.id());
        assertThat(response.status()).isEqualTo("OPEN");
        assertThat(store.rows)
                .singleElement()
                .isEqualTo(new FakeAppealStore.Row(
                        response.appealId(), decision.id(), A.value(), "Named after the river."));
    }

    @Test
    void anAppealWithoutABodyOrWithABlankReasonHasNoReason() {
        DecisionRecord first = stored(Decisions.blocked(A.value()));
        DecisionRecord second = stored(Decisions.review(A.value()));
        DecisionRecord third = stored(Decisions.review(A.value()));

        appeals.appeal(first.id(), A, null);
        appeals.appeal(second.id(), A, new AppealRequestBody(null));
        appeals.appeal(third.id(), A, because("  \t"));

        assertThat(store.rows).extracting(FakeAppealStore.Row::reason).containsOnlyNulls();
    }

    @Test
    void aSecondAppealWhileOneIsOpenAnswersWithTheSameItemAndQueuesNothing() {
        DecisionRecord decision = stored(Decisions.blocked(A.value()));

        AppealResponse first = appeals.appeal(decision.id(), A, because("First."));
        AppealResponse second = appeals.appeal(decision.id(), A, because("Second."));

        assertThat(second).isEqualTo(first);
        assertThat(store.rows)
                .singleElement()
                .extracting(FakeAppealStore.Row::reason)
                .isEqualTo("First.");
    }

    @Test
    void onceTheAppealIsResolvedTheClientMayAppealAgain() {
        DecisionRecord decision = stored(Decisions.blocked(A.value()));
        AppealResponse first = appeals.appeal(decision.id(), A, null);
        store.resolve(decision.id(), A.value());

        AppealResponse second = appeals.appeal(decision.id(), A, null);

        assertThat(second.appealId()).isNotEqualTo(first.appealId());
        assertThat(store.rows).hasSize(2);
    }

    @Test
    void anotherClientsDecisionIs404AndQueuesNothing() {
        DecisionRecord decision = stored(Decisions.blocked(A.value()));

        assertThatThrownBy(() -> appeals.appeal(decision.id(), B, because("Mine now.")))
                .isInstanceOfSatisfying(ApiProblem.class, problem -> {
                    assertThat(problem.status()).isEqualTo(HttpStatus.NOT_FOUND);
                    assertThat(problem.getMessage()).isEqualTo("No decision with that id.");
                });
        assertThat(store.rows).isEmpty();
        assertThat(repository.findClientIds).containsExactly(B.value());
    }

    @Test
    void anUnknownDecisionIs404() {
        assertThatThrownBy(() -> appeals.appeal(UUID.randomUUID(), A, null))
                .isInstanceOfSatisfying(
                        ApiProblem.class,
                        problem -> assertThat(problem.status()).isEqualTo(HttpStatus.NOT_FOUND));
    }

    @Test
    void aDecisionNotYetStoredIs503AndQueuesNothing() {
        DecisionRecord decision = Decisions.blocked(A.value());
        writer.submit(decision);

        assertThatThrownBy(() -> appeals.appeal(decision.id(), A, null))
                .isInstanceOfSatisfying(ApiProblem.class, problem -> {
                    assertThat(problem.status()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
                    assertThat(problem.retryAfter()).isPresent();
                });
        assertThat(store.rows).isEmpty();
    }

    @Test
    void aDecisionPastRetentionIs409() {
        DecisionRecord decision = stored(Decisions.blocked(A.value()));
        repository.hashedTexts.add(decision.id());

        assertThatThrownBy(() -> appeals.appeal(decision.id(), A, null))
                .isInstanceOfSatisfying(
                        ApiProblem.class,
                        problem -> assertThat(problem.status()).isEqualTo(HttpStatus.CONFLICT));
        assertThat(store.rows).isEmpty();
    }

    @Test
    void aReasonOverTheCapIs400NamingTheFieldNotTheValue() {
        DecisionRecord decision = stored(Decisions.blocked(A.value()));
        String tooLong = "zzbadword ".repeat(50) + "x";

        assertThatThrownBy(() -> appeals.appeal(decision.id(), A, because(tooLong)))
                .isInstanceOfSatisfying(ApiProblem.class, problem -> {
                    assertThat(problem.status()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(problem.getMessage()).isEqualTo("reason must be at most 500 code points.");
                });
        assertThat(store.rows).isEmpty();
    }

    @Test
    void aReasonAtTheCapCountedInCodePointsIsAccepted() {
        DecisionRecord decision = stored(Decisions.blocked(A.value()));
        String emoji = "😀".repeat(AppealService.REASON_MAX_CODE_POINTS);

        appeals.appeal(decision.id(), A, because(emoji));

        assertThat(store.rows)
                .singleElement()
                .extracting(FakeAppealStore.Row::reason)
                .isEqualTo(emoji);
    }

    @Test
    void aReasonWithAControlCharacterIs400() {
        DecisionRecord decision = stored(Decisions.blocked(A.value()));

        assertThatThrownBy(() -> appeals.appeal(decision.id(), A, because("zzbad\u0000word")))
                .isInstanceOfSatisfying(
                        ApiProblem.class,
                        problem -> assertThat(problem.getMessage())
                                .isEqualTo("reason must not contain control characters."));
    }

    @Test
    void anInvalidReasonIs400EvenForADecisionThatDoesNotExist() {
        assertThatThrownBy(() -> appeals.appeal(UUID.randomUUID(), A, because("\u0007")))
                .isInstanceOfSatisfying(
                        ApiProblem.class,
                        problem -> assertThat(problem.status()).isEqualTo(HttpStatus.BAD_REQUEST));
        assertThat(repository.findClientIds).isEmpty();
    }
}
