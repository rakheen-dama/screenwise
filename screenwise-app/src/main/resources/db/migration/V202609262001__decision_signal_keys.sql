-- decision_signal gets a primary key and a foreign key to its decision. A key to a partitioned table
-- must name the whole primary key, so each signal also carries its decision's created_at. The key
-- stops a decision partition being detached while its signals remain (docs/runbook/operations.md),
-- and the column is what a later partitioning of decision_signal by month would use.

ALTER TABLE decision_signal
    ADD COLUMN id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    ADD COLUMN decision_created_at timestamptz;

UPDATE decision_signal s
SET decision_created_at = d.created_at
FROM decision d
WHERE d.id = s.decision_id;

-- The writer inserts a decision and its signals in one transaction, so none should be orphaned; any
-- that are point at nothing and would block the key.
DELETE FROM decision_signal WHERE decision_created_at IS NULL;

ALTER TABLE decision_signal
    ALTER COLUMN decision_created_at SET NOT NULL,
    ADD CONSTRAINT decision_signal_decision_fk FOREIGN KEY (decision_id, decision_created_at)
        REFERENCES decision (id, created_at);
