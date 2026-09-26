-- Database backstop for the two-person rule (T-042): whoever approves a version did not create it.
-- The store refuses it first with a message; this catches any other path. Versions written without
-- an approval (the seed, the initial row) have approved_by null.
ALTER TABLE lexicon_version
    ADD CONSTRAINT lexicon_version_two_person CHECK (approved_by IS NULL OR approved_by <> created_by);
