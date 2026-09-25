-- Curated data the snapshot is built from (docs/design/10-data-model.md). Minimal columns and
-- constraints for the skeleton; T-030 adds check constraints and the rest.

CREATE TABLE lexicon_version (
    version        bigint      PRIMARY KEY,
    created_by     text        NOT NULL,
    approved_by    text,
    change_summary text        NOT NULL,
    created_at     timestamptz NOT NULL DEFAULT now()
);

-- Version 1 is the empty data set, so an unseeded database still yields a valid snapshot.
INSERT INTO lexicon_version (version, created_by, change_summary)
VALUES (1, 'migration', 'empty initial data set');

CREATE TABLE lexicon_entry (
    id              text        PRIMARY KEY,
    term            text        NOT NULL,
    variants        text[]      NOT NULL DEFAULT '{}',
    languages       text[]      NOT NULL,
    category        text        NOT NULL,
    target_group    text,
    severity        text        NOT NULL,
    match_mode      text        NOT NULL,
    fuzzy_tolerance smallint    NOT NULL DEFAULT 0,
    status          text        NOT NULL,
    provenance      text        NOT NULL,
    notes           text        NOT NULL DEFAULT '',
    updated_at      timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE lexicon_exception (
    entry_id text NOT NULL REFERENCES lexicon_entry (id) ON DELETE CASCADE,
    phrase   text NOT NULL,
    PRIMARY KEY (entry_id, phrase)
);

CREATE TABLE restricted_name (
    id          text        PRIMARY KEY,
    name        text        NOT NULL,
    aliases     text[]      NOT NULL DEFAULT '{}',
    list_type   text        NOT NULL,
    match_rule  text        NOT NULL,
    qualifiers  text[]      NOT NULL DEFAULT '{}',
    exceptions  text[]      NOT NULL DEFAULT '{}',
    legal_basis text        NOT NULL,
    owner       text        NOT NULL,
    review_date date        NOT NULL,
    status      text        NOT NULL,
    updated_at  timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE benign_vocab (
    token     text   NOT NULL,
    kind      text   NOT NULL,
    languages text[] NOT NULL,
    source    text   NOT NULL,
    licence   text   NOT NULL,
    PRIMARY KEY (token, kind, source)
);
