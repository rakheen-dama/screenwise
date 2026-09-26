-- Who drafted a lexicon entry in the console, so that activation can be refused to the same person
-- (two-person rule, docs/standards/security.md). Null for rows that arrived by seed import or
-- migration: their first person is the reviewer of the data PR, so any approver may activate them.
ALTER TABLE lexicon_entry ADD COLUMN created_by text;

COMMENT ON COLUMN lexicon_entry.created_by IS
    'Console username that drafted the row; null when it came from the seed import';
