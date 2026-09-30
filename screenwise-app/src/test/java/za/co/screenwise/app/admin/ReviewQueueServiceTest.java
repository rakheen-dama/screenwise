package za.co.screenwise.app.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import za.co.screenwise.app.platform.ApiProblem;

class ReviewQueueServiceTest {

    private final FakeReviewQueueStore store = new FakeReviewQueueStore();
    private final ReviewQueueService service = new ReviewQueueService(store);

    @Test
    void openReturnsTheStoresRowsAtOnePage() {
        QueueRow row =
                new QueueRow(UUID.randomUUID(), UUID.randomUUID(), "client-a", "R", Instant.EPOCH, null, null, false);
        store.rows.add(row);

        assertThat(service.open()).containsExactly(row);
        assertThat(store.lastLimit).isEqualTo(200);
    }

    @Test
    void outcomesMapToProblems() {
        UUID item = UUID.randomUUID();
        service.resolve(item, ReviewVerdict.ALLOW, "reviewer");

        store.next = ReviewQueueStore.Resolution.NOT_OPEN;
        assertThatThrownBy(() -> service.resolve(item, ReviewVerdict.ALLOW, "reviewer"))
                .isInstanceOfSatisfying(
                        ApiProblem.class, p -> assertThat(p.status().value()).isEqualTo(404));
        store.next = ReviewQueueStore.Resolution.DECISION_NOT_STORED;
        assertThatThrownBy(() -> service.resolve(item, ReviewVerdict.ALLOW, "reviewer"))
                .isInstanceOfSatisfying(
                        ApiProblem.class, p -> assertThat(p.status().value()).isEqualTo(409));
        assertThat(store.resolved).hasSize(3);
    }
}
