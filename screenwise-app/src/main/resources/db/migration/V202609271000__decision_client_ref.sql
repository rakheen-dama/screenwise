-- The client's own reference for a decision (API field clientRef, at most 128 code points), kept for
-- audit and idempotency (ADR 0011). One decision per reference cannot be a unique index: decision is
-- partitioned by month, and a unique index on it must include created_at. Instead the id of a
-- decision with a reference is derived from the reference and what was screened, and the writer
-- inserts it only if no decision has that id, under an advisory lock on the id.
ALTER TABLE decision ADD COLUMN client_ref text;
