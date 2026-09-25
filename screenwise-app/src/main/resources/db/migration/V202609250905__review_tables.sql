-- Phase 2 tables, created now with minimal columns so later tasks add columns rather than tables.
-- Every row carries client_id (design section 14); cross-client exemplar sharing is opt-in later.

CREATE TABLE deep_review (
    id          uuid        PRIMARY KEY,
    decision_id uuid        NOT NULL,
    client_id   text        NOT NULL,
    provider    text        NOT NULL,
    model       text        NOT NULL,
    output      jsonb       NOT NULL,
    verdict     text        NOT NULL,
    latency_ms  integer     NOT NULL,
    created_at  timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE human_review (
    id          uuid        PRIMARY KEY,
    decision_id uuid        NOT NULL,
    client_id   text        NOT NULL,
    reviewer_id text        NOT NULL,
    verdict     text        NOT NULL,
    labels      jsonb       NOT NULL DEFAULT '{}',
    notes       text        NOT NULL DEFAULT '',
    created_at  timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE review_queue_item (
    id          uuid        PRIMARY KEY,
    decision_id uuid        NOT NULL,
    client_id   text        NOT NULL,
    reason      text        NOT NULL,
    priority    integer     NOT NULL DEFAULT 0,
    status      text        NOT NULL,
    assigned_to text,
    created_at  timestamptz NOT NULL DEFAULT now()
);

-- embedding has no fixed dimension until a model is chosen (Phase 3), which also adds the HNSW index.
CREATE TABLE exemplar (
    id               uuid        PRIMARY KEY,
    client_id        text        NOT NULL,
    normalised_text  text        NOT NULL,
    embedding        vector,
    final_verdict    text        NOT NULL,
    labels           jsonb       NOT NULL DEFAULT '{}',
    source_review_id uuid,
    created_at       timestamptz NOT NULL DEFAULT now()
);

CREATE INDEX exemplar_text_trgm ON exemplar USING gin (normalised_text gin_trgm_ops);
