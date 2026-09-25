-- Decisions, partitioned by month on created_at. The primary key includes the partition key, as
-- Postgres requires. The app calls ensure_decision_partitions at start-up; T-030 schedules it.

CREATE TABLE decision (
    id              uuid             NOT NULL,
    client_id       text             NOT NULL,
    text_type       text             NOT NULL,
    policy_profile  text             NOT NULL,
    original_text   text             NOT NULL,
    normalised_text text             NOT NULL,
    verdict         text             NOT NULL,
    confidence      double precision NOT NULL,
    reason_codes    text[]           NOT NULL,
    lexicon_version bigint           NOT NULL,
    model_version   text             NOT NULL,
    policy_version  bigint           NOT NULL,
    created_at      timestamptz      NOT NULL,
    PRIMARY KEY (id, created_at)
) PARTITION BY RANGE (created_at);

CREATE INDEX decision_client_created ON decision (client_id, created_at);

-- Creates the partitions for the month containing `day` and the month after, if missing. Safe to
-- call from several instances at once.
-- Month boundaries are UTC.
CREATE FUNCTION ensure_decision_partitions(day date) RETURNS void
LANGUAGE plpgsql AS $$
DECLARE
    first_month date := date_trunc('month', day)::date;
    month_start date;
BEGIN
    FOR i IN 0..1 LOOP
        month_start := (first_month + make_interval(months => i))::date;
        BEGIN
            EXECUTE format(
                'CREATE TABLE IF NOT EXISTS %I PARTITION OF decision FOR VALUES FROM (%L) TO (%L)',
                'decision_' || to_char(month_start, 'YYYY_MM'),
                month_start::timestamp AT TIME ZONE 'UTC',
                (month_start + interval '1 month')::timestamp AT TIME ZONE 'UTC');
        EXCEPTION WHEN duplicate_table OR unique_violation THEN
            -- Another instance starting at the same moment created it first.
            NULL;
        END;
    END LOOP;
END;
$$;

-- decision_id is not a foreign key yet: one to a partitioned table needs created_at here too (T-030).
CREATE TABLE decision_signal (
    decision_id  uuid             NOT NULL,
    client_id    text             NOT NULL,
    source       text             NOT NULL,
    category     text             NOT NULL,
    target_group text,
    severity     text             NOT NULL,
    score        double precision NOT NULL,
    evidence     jsonb            NOT NULL
);

CREATE INDEX decision_signal_decision ON decision_signal (decision_id);
