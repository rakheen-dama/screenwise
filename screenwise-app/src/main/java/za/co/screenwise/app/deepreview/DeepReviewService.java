package za.co.screenwise.app.deepreview;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import za.co.screenwise.app.decision.DecisionLookup;
import za.co.screenwise.app.decision.DecisionResponse;
import za.co.screenwise.app.decision.StoredDecision;
import za.co.screenwise.app.platform.ApiProblem;
import za.co.screenwise.app.security.ClientId;
import za.co.screenwise.core.engine.SignalSource;
import za.co.screenwise.core.engine.Verdict;

/**
 * The second call: review one of the client's REVIEW decisions with the configured provider.
 *
 * <ul>
 *   <li>Only a REVIEW decision is reviewed (409 otherwise). A restricted-name hit is never sent to
 *       a provider, whatever its verdict: it is deterministic and final.
 *   <li>A decision already reviewed returns the stored outcome, so a retry queues nothing twice.
 *       Two concurrent calls may both ask the provider, but only the first to commit is stored and
 *       queued, and both answer with it.
 *   <li>A decision whose text retention has replaced by its hash is not reviewed (409): no provider
 *       or person could judge the hash, and an answer about it must never read as an ALLOW.
 *   <li>No provider configured, or a provider that throws, gives ESCALATED, never ALLOW.
 *   <li>ESCALATED puts the item on the human queue; the rule lives here, not in any provider.
 * </ul>
 *
 * <p>Phase 2 adds async mode with a webhook, and the timeouts and circuit breaking that
 * docs/standards/security.md requires once a real provider calls the network.
 */
@Service
public class DeepReviewService {

    static final String UNAVAILABLE = "Deep review was unavailable, so the item was escalated to a human reviewer.";

    private static final Logger log = LoggerFactory.getLogger(DeepReviewService.class);
    private static final String NONE = "none";

    private final DecisionLookup decisions;
    private final DeepReviewRepository reviews;
    private final Optional<DeepReviewProvider> provider;
    private final Clock clock;

    @Autowired
    DeepReviewService(
            DecisionLookup decisions,
            DeepReviewRepository reviews,
            ObjectProvider<DeepReviewProvider> provider,
            Clock clock) {
        // getIfAvailable, not getIfUnique: two providers is a configuration bug and must stop start-up
        // rather than silently escalate everything.
        this(decisions, reviews, Optional.ofNullable(provider.getIfAvailable()), clock);
        log.info(
                "Deep-review provider: {}",
                this.provider.map(DeepReviewProvider::name).orElse("none (every deep review escalates)"));
    }

    DeepReviewService(
            DecisionLookup decisions,
            DeepReviewRepository reviews,
            Optional<DeepReviewProvider> provider,
            Clock clock) {
        this.decisions = decisions;
        this.reviews = reviews;
        this.provider = provider;
        this.clock = clock;
    }

    /**
     * Reviews decision {@code id} for {@code client}.
     *
     * @throws ApiProblem 404 if the client has no such decision, 409 if it is not a REVIEW
     */
    public DecisionResponse review(UUID id, ClientId client) {
        StoredDecision decision =
                decisions.findStored(id, client).orElseThrow(() -> ApiProblem.notFound("No decision with that id."));
        Optional<DeepReviewOutcome> earlier = reviews.find(id, client.value());
        if (earlier.isPresent()) {
            return response(decision, earlier.get());
        }
        if (decision.verdict() != Verdict.REVIEW || hasRestrictedName(decision)) {
            throw ApiProblem.conflict("Only a REVIEW decision can be deep-reviewed.");
        }
        if (decision.textHashed()) {
            throw ApiProblem.conflict("The decision is past its retention period, so its text is no longer held.");
        }
        Instant start = clock.instant();
        DeepReviewOutcome outcome = ask(decision);
        int latency = (int) Math.min(
                Integer.MAX_VALUE, Duration.between(start, clock.instant()).toMillis());
        DeepReviewOutcome stored = reviews.record(new DeepReviewRecord(
                UUID.randomUUID(),
                id,
                client.value(),
                provider.map(DeepReviewProvider::name).orElse(NONE),
                provider.map(DeepReviewProvider::model).orElse(NONE),
                outcome,
                latency));
        return response(decision, stored);
    }

    private DeepReviewOutcome ask(StoredDecision decision) {
        if (provider.isEmpty()) {
            return new DeepReviewOutcome(DeepReviewOutcome.Verdict.ESCALATED, UNAVAILABLE);
        }
        try {
            return provider.get().review(new DeepReviewRequest(decision));
        } catch (RuntimeException e) {
            // Class only: a provider's message can quote the text it was sent.
            log.warn(
                    "Deep review of decision {} failed, escalating: {}",
                    decision.id(),
                    e.getClass().getName());
            return new DeepReviewOutcome(DeepReviewOutcome.Verdict.ESCALATED, UNAVAILABLE);
        }
    }

    private static boolean hasRestrictedName(StoredDecision decision) {
        return decision.signals().stream().anyMatch(signal -> signal.source() == SignalSource.RESTRICTED_NAME);
    }

    private static DecisionResponse response(StoredDecision decision, DeepReviewOutcome outcome) {
        return DecisionResponse.of(decision, outcome.verdict().toDecisionVerdict(), outcome.rationale());
    }
}
