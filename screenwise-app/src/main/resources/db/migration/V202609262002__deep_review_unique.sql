-- One deep review per client and decision, so two concurrent calls cannot both store and queue;
-- JdbcDeepReviewRepository.record inserts with ON CONFLICT DO NOTHING and returns the stored row.
-- A database that already holds duplicates keeps the first, which is the one the API returned.
-- Their review_queue_item rows stay: only a development database can hold duplicates, and a
-- reviewer resolving an extra item does no harm.
DELETE FROM deep_review later
USING deep_review earlier
WHERE later.client_id = earlier.client_id
  AND later.decision_id = earlier.decision_id
  AND (later.created_at, later.id) > (earlier.created_at, earlier.id);

CREATE UNIQUE INDEX deep_review_client_decision ON deep_review (client_id, decision_id);
