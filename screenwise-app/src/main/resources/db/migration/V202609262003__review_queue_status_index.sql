-- The console lists OPEN items oldest first (JdbcReviewQueueStore).
CREATE INDEX review_queue_item_status_created ON review_queue_item (status, created_at);
