-- Versioned policy profiles. Filled from T-025, when profiles become data; until then the snapshot
-- uses the built-in default profile.
CREATE TABLE policy_profile (
    name       text        NOT NULL,
    version    bigint      NOT NULL,
    rules      jsonb       NOT NULL,
    status     text        NOT NULL,
    created_at timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (name, version)
);
