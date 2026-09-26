-- Who drafted a lexicon entry in the console, so that activation can be refused to the same person
-- (two-person rule, docs/standards/security.md). Null for rows that arrived by seed import: for
-- now any approver may activate such a DRAFT, on the assumption that the data PR's review was its
-- first person. Whether that holds for unreviewed LLM-drafted rows is an open inbox question (T-042).
ALTER TABLE lexicon_entry ADD COLUMN created_by text;

COMMENT ON COLUMN lexicon_entry.created_by IS
    'Console username that drafted the row; null when it came from the seed import';
