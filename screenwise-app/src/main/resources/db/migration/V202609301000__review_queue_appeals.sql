-- Appeals (T-035): a client's POST /v1/decisions/{id}/appeal queues the decision for a human with
-- reason APPEAL. The client's own reason is screened text: never logged, and cleared by the
-- retention job once the item is older than the retention period, as decision text is hashed.
ALTER TABLE review_queue_item
    ADD COLUMN appeal_reason text;

-- One open appeal per client and decision, so a repeated or concurrent appeal queues nothing twice;
-- JdbcAppealStore inserts with ON CONFLICT DO NOTHING and returns the open item. Once a reviewer
-- resolves it (status DONE), the client may appeal again.
CREATE UNIQUE INDEX review_queue_item_open_appeal ON review_queue_item (client_id, decision_id)
    WHERE reason = 'APPEAL' AND status = 'OPEN';

-- Serves the retention job's sweep; only items still holding a reason are indexed.
CREATE INDEX review_queue_item_appeal_reason_created ON review_queue_item (created_at)
    WHERE appeal_reason IS NOT NULL;
