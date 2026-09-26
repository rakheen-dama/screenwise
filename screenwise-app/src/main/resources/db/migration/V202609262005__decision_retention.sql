-- Retention (design section 14): when the retention job replaced original_text with its salted hash.
-- Null while the text is still the original. A flag rather than a test on the text's shape, so a
-- client cannot keep a text past retention by submitting one that looks like a hash.
ALTER TABLE decision ADD COLUMN original_text_hashed_at timestamptz;

-- What the job looks for; a row leaves this index once hashed, so it stays the size of the
-- retention window rather than growing with history.
CREATE INDEX decision_text_unhashed ON decision (created_at) WHERE original_text_hashed_at IS NULL;
