-- Enum-like columns accept only the constants the code writes, and scores stay in range. Each IN list
-- mirrors a Java enum; EnumCheckConstraintTest fails when they drift, so a new constant comes with a
-- migration that drops and re-adds its constraint. policy_profile.status waits for T-043, which
-- defines its values; provenance is free text.

ALTER TABLE lexicon_version
    ADD CONSTRAINT lexicon_version_positive CHECK (version >= 1);

ALTER TABLE lexicon_entry
    ADD CONSTRAINT lexicon_entry_category CHECK (category IN (
        'PROFANITY', 'HATE_SPEECH', 'INSULT', 'HARASSMENT_OR_ABUSE', 'SEXUAL', 'VIOLENCE_OR_THREAT',
        'GRAPHIC', 'INCITEMENT_POLITICAL', 'HARMFUL_ACCUSATION', 'CRIMINAL_AFFILIATION',
        'SCAM_OR_IMPERSONATION', 'RESTRICTED_NAME')),
    ADD CONSTRAINT lexicon_entry_target_group CHECK (target_group IN (
        'RACE', 'NATIONALITY', 'ETHNICITY', 'RELIGION', 'SEXUAL_ORIENTATION_GENDER_IDENTITY', 'GENDER',
        'DISABILITY', 'ALBINISM', 'HIV_STATUS')),
    ADD CONSTRAINT lexicon_entry_severity CHECK (severity IN ('NONE', 'LOW', 'MEDIUM', 'HIGH', 'SEVERE')),
    ADD CONSTRAINT lexicon_entry_match_mode CHECK (match_mode IN ('WHOLE_WORD', 'PREFIX', 'STEM', 'ANYWHERE')),
    ADD CONSTRAINT lexicon_entry_status CHECK (status IN ('DRAFT', 'ACTIVE', 'RETIRED')),
    ADD CONSTRAINT lexicon_entry_fuzzy_tolerance CHECK (fuzzy_tolerance BETWEEN 0 AND 2);

ALTER TABLE restricted_name
    ADD CONSTRAINT restricted_name_list_type CHECK (list_type IN (
        'IMPERSONATION', 'STATUTORY', 'PROTECTED_MARK', 'CLIENT_BRAND')),
    ADD CONSTRAINT restricted_name_match_rule CHECK (match_rule IN (
        'EXACT', 'CONTAINS_WORD', 'CONTAINS_WITH_QUALIFIER')),
    ADD CONSTRAINT restricted_name_status CHECK (status IN ('DRAFT', 'ACTIVE', 'RETIRED'));

ALTER TABLE benign_vocab
    ADD CONSTRAINT benign_vocab_kind CHECK (kind IN ('NAME', 'PLACE', 'WORD'));

-- Added to the partitioned parent, so every partition, present and future, carries them.
ALTER TABLE decision
    ADD CONSTRAINT decision_text_type CHECK (text_type IN ('GROUP_NAME')),
    ADD CONSTRAINT decision_verdict CHECK (verdict IN ('ALLOW', 'BLOCK', 'REVIEW')),
    ADD CONSTRAINT decision_confidence CHECK (confidence BETWEEN 0 AND 1);

ALTER TABLE decision_signal
    ADD CONSTRAINT decision_signal_source CHECK (source IN (
        'RESTRICTED_NAME', 'LEXICON', 'LEXICON_FUZZY', 'MODEL', 'SIMILARITY', 'PAST_DECISION')),
    ADD CONSTRAINT decision_signal_category CHECK (category IN (
        'PROFANITY', 'HATE_SPEECH', 'INSULT', 'HARASSMENT_OR_ABUSE', 'SEXUAL', 'VIOLENCE_OR_THREAT',
        'GRAPHIC', 'INCITEMENT_POLITICAL', 'HARMFUL_ACCUSATION', 'CRIMINAL_AFFILIATION',
        'SCAM_OR_IMPERSONATION', 'RESTRICTED_NAME')),
    ADD CONSTRAINT decision_signal_target_group CHECK (target_group IN (
        'RACE', 'NATIONALITY', 'ETHNICITY', 'RELIGION', 'SEXUAL_ORIENTATION_GENDER_IDENTITY', 'GENDER',
        'DISABILITY', 'ALBINISM', 'HIV_STATUS')),
    ADD CONSTRAINT decision_signal_severity CHECK (severity IN ('NONE', 'LOW', 'MEDIUM', 'HIGH', 'SEVERE')),
    ADD CONSTRAINT decision_signal_score CHECK (score BETWEEN 0 AND 1);

ALTER TABLE deep_review
    ADD CONSTRAINT deep_review_verdict CHECK (verdict IN ('ALLOW', 'BLOCK', 'ESCALATED')),
    ADD CONSTRAINT deep_review_latency CHECK (latency_ms >= 0);

ALTER TABLE human_review
    ADD CONSTRAINT human_review_verdict CHECK (verdict IN ('ALLOW', 'BLOCK'));

ALTER TABLE review_queue_item
    ADD CONSTRAINT review_queue_item_status CHECK (status IN ('OPEN', 'DONE'));

ALTER TABLE exemplar
    ADD CONSTRAINT exemplar_final_verdict CHECK (final_verdict IN ('ALLOW', 'BLOCK'));
