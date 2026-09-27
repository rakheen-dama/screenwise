-- Policy profiles as data (T-043, docs/design/09-policy-profiles.md). A row is one version of a named
-- profile; its rules column holds the thresholds, the uncertainty rule and the verified owners in the
-- form PolicyProfileJson reads. Every instance serves the ACTIVE version of each name and reloads when
-- that set changes.

-- Status mirrors EntryStatus (EnumCheckConstraintTest keeps them in step).
ALTER TABLE policy_profile
    ADD CONSTRAINT policy_profile_status CHECK (status IN ('DRAFT', 'ACTIVE', 'RETIRED')),
    ADD CONSTRAINT policy_profile_version_positive CHECK (version >= 1);

-- At most one ACTIVE version per name: activating a version retires the previous one in the same
-- transaction (runbook, Policy profiles).
CREATE UNIQUE INDEX policy_profile_one_active ON policy_profile (name) WHERE status = 'ACTIVE';

-- A version is one set of rules for good: every decision records the version it was made under, and
-- the reloader only notices a change of version. Only status may change; new rules are a new version.
CREATE FUNCTION policy_profile_immutable() RETURNS trigger
LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION 'policy_profile % version %: only status may change; insert a new version',
        OLD.name, OLD.version
        USING ERRCODE = 'integrity_constraint_violation';
END;
$$;

CREATE TRIGGER policy_profile_immutable
BEFORE UPDATE OF name, version, rules ON policy_profile
FOR EACH ROW
WHEN (OLD.name IS DISTINCT FROM NEW.name
      OR OLD.version IS DISTINCT FROM NEW.version
      OR OLD.rules IS DISTINCT FROM NEW.rules)
EXECUTE FUNCTION policy_profile_immutable();

-- Any change to the table tells every instance to check its versions, as a lexicon_version insert
-- does. Once per statement: an activation that retires one row and inserts another sends one
-- notification, delivered on commit.
CREATE FUNCTION notify_policy_profile_change() RETURNS trigger
LANGUAGE plpgsql AS $$
BEGIN
    PERFORM pg_notify('screenwise_versions', 'policy_profile');
    RETURN NULL;
END;
$$;

CREATE TRIGGER policy_profile_notify
AFTER INSERT OR UPDATE OR DELETE ON policy_profile
FOR EACH STATEMENT EXECUTE FUNCTION notify_policy_profile_change();

-- The core's built-in profiles, version 1 (PolicyProfile.builtIn(); PolicyProfileSeedTest proves they
-- are equal). Placeholder thresholds, to tune on real data (design section 13).
INSERT INTO policy_profile (name, version, rules, status) VALUES
('default', 1, $json$
{
  "thresholds": {
    "PROFANITY": {"LOW": {"review": 1.0, "block": 1.0}, "MEDIUM": {"review": 0.5, "block": 1.0}, "HIGH": {"review": 0.5, "block": 0.8}, "SEVERE": {"review": 0.5, "block": 0.8}},
    "HATE_SPEECH": {"LOW": {"review": 0.5, "block": 1.0}, "MEDIUM": {"review": 0.5, "block": 0.8}, "HIGH": {"review": 0.5, "block": 0.8}, "SEVERE": {"review": 0.5, "block": 0.8}},
    "INSULT": {"LOW": {"review": 1.0, "block": 1.0}, "MEDIUM": {"review": 0.5, "block": 1.0}, "HIGH": {"review": 0.5, "block": 0.8}, "SEVERE": {"review": 0.5, "block": 0.8}},
    "HARASSMENT_OR_ABUSE": {"LOW": {"review": 0.5, "block": 1.0}, "MEDIUM": {"review": 0.5, "block": 0.8}, "HIGH": {"review": 0.5, "block": 0.8}, "SEVERE": {"review": 0.5, "block": 0.8}},
    "SEXUAL": {"LOW": {"review": 1.0, "block": 1.0}, "MEDIUM": {"review": 0.5, "block": 1.0}, "HIGH": {"review": 0.5, "block": 0.8}, "SEVERE": {"review": 0.5, "block": 0.8}},
    "VIOLENCE_OR_THREAT": {"LOW": {"review": 0.5, "block": 1.0}, "MEDIUM": {"review": 0.5, "block": 0.8}, "HIGH": {"review": 0.5, "block": 0.8}, "SEVERE": {"review": 0.5, "block": 0.8}},
    "GRAPHIC": {"LOW": {"review": 1.0, "block": 1.0}, "MEDIUM": {"review": 0.5, "block": 1.0}, "HIGH": {"review": 0.5, "block": 0.8}, "SEVERE": {"review": 0.5, "block": 0.8}},
    "INCITEMENT_POLITICAL": {"LOW": {"review": 0.5, "block": 1.0}, "MEDIUM": {"review": 0.5, "block": 0.8}, "HIGH": {"review": 0.5, "block": 0.8}, "SEVERE": {"review": 0.5, "block": 0.8}},
    "HARMFUL_ACCUSATION": {"LOW": {"review": 0.5, "block": 1.0}, "MEDIUM": {"review": 0.5, "block": 0.8}, "HIGH": {"review": 0.5, "block": 0.8}, "SEVERE": {"review": 0.5, "block": 0.8}},
    "CRIMINAL_AFFILIATION": {"LOW": {"review": 0.5, "block": 1.0}, "MEDIUM": {"review": 0.5, "block": 0.8}, "HIGH": {"review": 0.5, "block": 0.8}, "SEVERE": {"review": 0.5, "block": 0.8}},
    "SCAM_OR_IMPERSONATION": {"LOW": {"review": 0.5, "block": 1.0}, "MEDIUM": {"review": 0.5, "block": 0.8}, "HIGH": {"review": 0.5, "block": 0.8}, "SEVERE": {"review": 0.5, "block": 0.8}}
  },
  "uncertainty": {"minimumCoverage": 0.6, "modelConfidence": 0.9},
  "verifiedOwners": []
}
$json$, 'ACTIVE'),
('strict', 1, $json$
{
  "thresholds": {
    "PROFANITY": {"LOW": {"review": 0.5, "block": 0.8}, "MEDIUM": {"review": 0.5, "block": 0.8}, "HIGH": {"review": 0.5, "block": 0.8}, "SEVERE": {"review": 0.5, "block": 0.8}},
    "HATE_SPEECH": {"LOW": {"review": 0.5, "block": 0.8}, "MEDIUM": {"review": 0.5, "block": 0.8}, "HIGH": {"review": 0.5, "block": 0.8}, "SEVERE": {"review": 0.5, "block": 0.8}},
    "INSULT": {"LOW": {"review": 0.5, "block": 0.8}, "MEDIUM": {"review": 0.5, "block": 0.8}, "HIGH": {"review": 0.5, "block": 0.8}, "SEVERE": {"review": 0.5, "block": 0.8}},
    "HARASSMENT_OR_ABUSE": {"LOW": {"review": 0.5, "block": 0.8}, "MEDIUM": {"review": 0.5, "block": 0.8}, "HIGH": {"review": 0.5, "block": 0.8}, "SEVERE": {"review": 0.5, "block": 0.8}},
    "SEXUAL": {"LOW": {"review": 0.5, "block": 0.8}, "MEDIUM": {"review": 0.5, "block": 0.8}, "HIGH": {"review": 0.5, "block": 0.8}, "SEVERE": {"review": 0.5, "block": 0.8}},
    "VIOLENCE_OR_THREAT": {"LOW": {"review": 0.5, "block": 0.8}, "MEDIUM": {"review": 0.5, "block": 0.8}, "HIGH": {"review": 0.5, "block": 0.8}, "SEVERE": {"review": 0.5, "block": 0.8}},
    "GRAPHIC": {"LOW": {"review": 0.5, "block": 0.8}, "MEDIUM": {"review": 0.5, "block": 0.8}, "HIGH": {"review": 0.5, "block": 0.8}, "SEVERE": {"review": 0.5, "block": 0.8}},
    "INCITEMENT_POLITICAL": {"LOW": {"review": 0.5, "block": 0.8}, "MEDIUM": {"review": 0.5, "block": 0.8}, "HIGH": {"review": 0.5, "block": 0.8}, "SEVERE": {"review": 0.5, "block": 0.8}},
    "HARMFUL_ACCUSATION": {"LOW": {"review": 0.5, "block": 0.8}, "MEDIUM": {"review": 0.5, "block": 0.8}, "HIGH": {"review": 0.5, "block": 0.8}, "SEVERE": {"review": 0.5, "block": 0.8}},
    "CRIMINAL_AFFILIATION": {"LOW": {"review": 0.5, "block": 0.8}, "MEDIUM": {"review": 0.5, "block": 0.8}, "HIGH": {"review": 0.5, "block": 0.8}, "SEVERE": {"review": 0.5, "block": 0.8}},
    "SCAM_OR_IMPERSONATION": {"LOW": {"review": 0.5, "block": 0.8}, "MEDIUM": {"review": 0.5, "block": 0.8}, "HIGH": {"review": 0.5, "block": 0.8}, "SEVERE": {"review": 0.5, "block": 0.8}}
  },
  "uncertainty": {"minimumCoverage": 0.8, "modelConfidence": 0.9},
  "verifiedOwners": []
}
$json$, 'ACTIVE'),
('lenient', 1, $json$
{
  "thresholds": {
    "PROFANITY": {"LOW": {"review": 1.0, "block": 1.0}, "MEDIUM": {"review": 1.0, "block": 1.0}, "HIGH": {"review": 0.5, "block": 1.0}, "SEVERE": {"review": 0.5, "block": 0.8}},
    "HATE_SPEECH": {"LOW": {"review": 1.0, "block": 1.0}, "MEDIUM": {"review": 0.5, "block": 1.0}, "HIGH": {"review": 0.5, "block": 0.8}, "SEVERE": {"review": 0.5, "block": 0.8}},
    "INSULT": {"LOW": {"review": 1.0, "block": 1.0}, "MEDIUM": {"review": 1.0, "block": 1.0}, "HIGH": {"review": 0.5, "block": 1.0}, "SEVERE": {"review": 0.5, "block": 0.8}},
    "HARASSMENT_OR_ABUSE": {"LOW": {"review": 1.0, "block": 1.0}, "MEDIUM": {"review": 0.5, "block": 1.0}, "HIGH": {"review": 0.5, "block": 0.8}, "SEVERE": {"review": 0.5, "block": 0.8}},
    "SEXUAL": {"LOW": {"review": 1.0, "block": 1.0}, "MEDIUM": {"review": 1.0, "block": 1.0}, "HIGH": {"review": 0.5, "block": 1.0}, "SEVERE": {"review": 0.5, "block": 0.8}},
    "VIOLENCE_OR_THREAT": {"LOW": {"review": 1.0, "block": 1.0}, "MEDIUM": {"review": 0.5, "block": 1.0}, "HIGH": {"review": 0.5, "block": 0.8}, "SEVERE": {"review": 0.5, "block": 0.8}},
    "GRAPHIC": {"LOW": {"review": 1.0, "block": 1.0}, "MEDIUM": {"review": 1.0, "block": 1.0}, "HIGH": {"review": 0.5, "block": 1.0}, "SEVERE": {"review": 0.5, "block": 0.8}},
    "INCITEMENT_POLITICAL": {"LOW": {"review": 1.0, "block": 1.0}, "MEDIUM": {"review": 0.5, "block": 1.0}, "HIGH": {"review": 0.5, "block": 0.8}, "SEVERE": {"review": 0.5, "block": 0.8}},
    "HARMFUL_ACCUSATION": {"LOW": {"review": 1.0, "block": 1.0}, "MEDIUM": {"review": 0.5, "block": 1.0}, "HIGH": {"review": 0.5, "block": 0.8}, "SEVERE": {"review": 0.5, "block": 0.8}},
    "CRIMINAL_AFFILIATION": {"LOW": {"review": 1.0, "block": 1.0}, "MEDIUM": {"review": 0.5, "block": 1.0}, "HIGH": {"review": 0.5, "block": 0.8}, "SEVERE": {"review": 0.5, "block": 0.8}},
    "SCAM_OR_IMPERSONATION": {"LOW": {"review": 1.0, "block": 1.0}, "MEDIUM": {"review": 0.5, "block": 1.0}, "HIGH": {"review": 0.5, "block": 0.8}, "SEVERE": {"review": 0.5, "block": 0.8}}
  },
  "uncertainty": {"minimumCoverage": 0.4, "modelConfidence": 0.9},
  "verifiedOwners": []
}
$json$, 'ACTIVE');
