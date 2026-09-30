-- Appeals (T-035): a client's POST /v1/decisions/{id}/appeal queues the decision for a human with
-- reason APPEAL. The client's own reason is screened text: never logged, bounded like the API bounds
-- it (char_length counts code points, as the API does), and cleared by the retention job once the
-- item is older than the retention period, as decision text is hashed.
ALTER TABLE review_queue_item
    ADD COLUMN appeal_reason text,
    ADD CONSTRAINT review_queue_item_appeal_reason_length CHECK (char_length(appeal_reason) <= 500);

-- A reviewer decides a decision once at a time: at most one OPEN item per client and decision,
-- whatever queued it. Deep review and appeals insert with ON CONFLICT DO NOTHING, so an appeal of an
-- escalated decision answers with the escalation's item, and a repeated or concurrent appeal queues
-- nothing twice. Once the item is DONE, the decision may be queued again.
-- Only a development database can hold duplicates (a decision was deep-reviewed twice before
-- V202609262002); the oldest stays open and the rest are closed, unassigned, without a verdict.
UPDATE review_queue_item later
SET status = 'DONE'
FROM review_queue_item earlier
WHERE later.status = 'OPEN'
  AND earlier.status = 'OPEN'
  AND later.client_id = earlier.client_id
  AND later.decision_id = earlier.decision_id
  AND (later.created_at, later.id) > (earlier.created_at, earlier.id);

CREATE UNIQUE INDEX review_queue_item_one_open ON review_queue_item (client_id, decision_id)
    WHERE status = 'OPEN';

-- Serves the retention job's sweep; only items still holding a reason are indexed.
CREATE INDEX review_queue_item_appeal_reason_created ON review_queue_item (created_at)
    WHERE appeal_reason IS NOT NULL;
