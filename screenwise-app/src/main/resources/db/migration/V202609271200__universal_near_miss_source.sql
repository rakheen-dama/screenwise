-- A universal lexicon entry's near miss on a benign word is its own signal source (T-048,
-- docs/design/04-tier1-pipeline.md section 5.2). Replaces the check from V202609262000; the new
-- value is additive, so every stored row still passes.
ALTER TABLE decision_signal
    DROP CONSTRAINT decision_signal_source,
    ADD CONSTRAINT decision_signal_source CHECK (source IN (
        'RESTRICTED_NAME', 'LEXICON', 'LEXICON_FUZZY', 'LEXICON_FUZZY_BENIGN', 'MODEL', 'SIMILARITY',
        'PAST_DECISION'));
