package za.co.screenwise.app.admin;

import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import za.co.screenwise.app.platform.ApiProblem;

/**
 * Lists the human review queue and applies a reviewer's verdict. Items come from deep-review
 * escalations and client appeals; a verdict on either becomes the decision's current state, which
 * the client reads from {@code GET /v1/decisions/{id}}.
 */
@Service
class ReviewQueueService {

    static final int PAGE = 200;

    private final ReviewQueueStore store;

    ReviewQueueService(ReviewQueueStore store) {
        this.store = store;
    }

    List<QueueRow> open() {
        return store.openAcrossClients(PAGE);
    }

    /**
     * Records {@code reviewer}'s verdict on queue item {@code itemId}.
     *
     * @throws ApiProblem 404 if the item is not open (unknown, or already resolved), 409 if its
     *     decision is not stored yet
     */
    void resolve(UUID itemId, ReviewVerdict verdict, String reviewer) {
        switch (store.resolve(itemId, verdict, reviewer)) {
            case RESOLVED -> {}
            case NOT_OPEN -> throw ApiProblem.notFound("No open queue item with that id.");
            case DECISION_NOT_STORED ->
                throw ApiProblem.conflict("The decision is not stored yet; try again in a moment.");
        }
    }
}
