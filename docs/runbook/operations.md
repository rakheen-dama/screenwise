# Operations

What an operator sees while the service runs, and what to do about it. Importing data is in `import.md`; starting an environment, probes, releases and rollback in `deploy.md`; every setting in `configuration.md`.

## Snapshot reload

Every instance serves screening from an in-memory snapshot of the lexicon, restricted names, vocabulary and ACTIVE policy profiles (ADR 0003). The snapshot is rebuilt, never edited: when a new `lexicon_version` row is committed, or any change to `policy_profile` is (see Policy profiles), Postgres notifies every instance (`LISTEN screenwise_versions`), the instance reads the data in one repeatable-read transaction, builds a new snapshot on a background thread and swaps it in atomically. A 60-second poll (`screenwise.snapshot.poll-interval`) catches a notification missed while the listener was disconnected. Screening never waits on any of this.

### States

`/actuator/health` and `/actuator/info`, both behind a `screenwise.ops` token (the two probes are open, and show details to that token only) (see API tokens and limits), report the reload state under `snapshot`.

| State | Meaning | Action |
| --- | --- | --- |
| `CURRENT` | The served lexicon version and policy profile versions are the ones the database holds, as of `lastCheckedAt` | None |
| `DEGRADED` | A version check, a load or a build failed. The previous snapshot keeps serving, so answers are still valid but may be stale. `lastFailure` in health names the exception class; every poll and every notification retries | See below |

DEGRADED is not DOWN on purpose: every instance fails the same bad data at once, and taking the whole service out of traffic over a problem that does not change its answers would be worse than serving the last good version.

### When an instance is DEGRADED

1. **`lastFailure` is a connection or JDBC exception** (for example `CannotGetJdbcConnectionException`): the database is away or unreachable. Check the database and the network first. The instance recovers on its own: the next poll finds the version, or the listener reconnects and checks. Nothing to do on the instance.
2. **`lastFailure` is `SnapshotLoadException`**: a stored row cannot be mapped (an unknown category or severity, a blank term, a policy profile's `rules` missing a field or with thresholds out of order). The exception message names the row id (for a profile, its name and version) and the field, never the text; it is logged at DEBUG only, so set `logging.level.za.co.screenwise.app.screening=DEBUG` to read it. Fix the row, or roll the data back by re-importing the previous files; the next activation's notification reloads at once. A policy profile row cannot be fixed in place: retire the bad version and reactivate the previous one, or activate a corrected new version (see Policy profiles).
3. **`lastFailure` is `IllegalArgumentException`**: the core engine rejected the data set (a version below 1, duplicate policy names). Same remedy as 2.
4. **`lastFailure` is `IllegalStateException`**: no `default` policy profile is ACTIVE. Requests that name no profile get `default`, so the instance keeps the old snapshot rather than serve without it. Activate a `default` version (see Policy profiles).
5. **The state stays DEGRADED after the database is back**: look at `screenwise.snapshot.check.age`. If it keeps growing, the poll thread is stuck or the instance cannot reach the database while other clients can; restart the instance.

Retries take no backoff of their own. A check against a dead database costs the reload thread up to the pool's connection timeout (30 seconds by default), bounded to one poll plus one post-reconnect check per listener backoff period, so the cost is a WARN line a minute while the database is away. That line is the alertable condition; it is not deduplicated.

### The listener

The listener holds one connection outside the pool. On any error it reconnects after a wait that doubles from `screenwise.snapshot.reconnect-delay` (5 s) up to `reconnect-max-delay` (60 s, never longer than the poll) with jitter, and checks the version once after every reconnect. Every `poll-interval` it sends `SELECT 1` on that connection with a socket timeout of half the poll interval, so a half-open socket fails within about a minute and a half instead of when the kernel stops retransmitting (about 15 minutes on Linux). `screenwise.snapshot.listener.reconnects` counts failed and lost connections; a steady rise while the database is healthy means the network between the instance and the database is dropping idle connections.

### What to watch

- `screenwise.snapshot.check.age` above about three poll intervals: the instance has not read the version for minutes; treat like DEGRADED.
- `snapshot.state = DEGRADED` for longer than a poll interval after the database is back.
- `screenwise.snapshot.age` alone means nothing: a lexicon nobody changed for a month gives an age of a month on a healthy instance. Compare it across instances instead: one instance far behind the others has missed a reload.
- `screenwise.snapshot.reload.duration` growing with the lexicon: ADR 0003 says a rebuild longer than the five-minute freshness target is the sign the in-process design is wrong.

Every metric is listed in `metrics.md`.

## Policy profiles

A policy profile turns signals into a verdict (design section 10). Each row of `policy_profile` is one version of a named profile; its `rules` column holds the thresholds, the uncertainty rule and the verified owners as JSON, in the form `PolicyProfileJson` documents. The migration seeds `default`, `strict` and `lenient` at version 1. Every instance serves the ACTIVE version of each name, and every decision records the version it was made under.

Phase 1 has no console page for profiles: activating a version is a database operation, reviewed like a data change. The table enforces the rules that keep versions meaningful:

- A name has at most one ACTIVE version (`policy_profile_one_active`), so activation retires the previous version in the same transaction.
- A stored version's `name`, `version` and `rules` never change; only `status` does. New rules are a new version. Only a DRAFT may be deleted, a version that has left DRAFT never returns to it, and the table cannot be truncated, so a version never comes back with other rules.
- Names are lower-case identifiers (`policy_profile_name`).
- Every insert, status change and delete writes an `audit_log` row (`policy.create`, `policy.status`, `policy.delete`) whose actor is the database role that made it, so connect as your own role, not the application's. The trigger runs with your rights, so that role needs INSERT on `audit_log` as well as on `policy_profile`. The `policy.create` row carries an MD5 of the rules.
- Any committed change notifies every instance, which reloads within seconds.

To activate new rules for `default`, as one transaction:

```sql
BEGIN;
UPDATE policy_profile SET status = 'RETIRED' WHERE name = 'default' AND status = 'ACTIVE';
INSERT INTO policy_profile (name, version, rules, status)
VALUES ('default', 2, '<the complete rules JSON>'::jsonb, 'ACTIVE');
COMMIT;
```

`jsonb` keeps only the last of two equal keys, so a key written twice is not an error: check the rules you read back. Start from the current version's `rules` (`SELECT rules FROM policy_profile WHERE name = 'default' AND status = 'ACTIVE'`) and change only what you mean to. Every category but `RESTRICTED_NAME` needs thresholds at `LOW`, `MEDIUM`, `HIGH` and `SEVERE`; each pair is `{"review": r, "block": b}` with `0 <= r <= b <= 1`, and `1.0` means never. A new profile name is an INSERT alone; clients can use it once the instances have reloaded.

Afterwards `/actuator/info` lists the new version under `screenwise.versions.policy` on every instance. If an instance goes DEGRADED with `SnapshotLoadException`, the rules did not parse; it keeps serving the previous version. To roll back, retire the bad version and set the previous one ACTIVE again in one transaction; a retired version cannot be deleted, because decisions refer to it.

## Logs and traces

Logs are one ECS JSON object per line on standard output. Screened text, normalised text and matched terms never appear at INFO or above (`e2e/tests/api/redaction.spec.ts` proves it against the real log on every run); they are wrapped in `Redacted`, which prints only a code-point count. Exceptions on the request path are logged by class at ERROR, with the stack only at DEBUG.

A line written inside a request carries `traceId` and `spanId`. At DEBUG, `za.co.screenwise.app.screening.ScreeningService` writes `Decision <id>: <verdict> in <n> µs` for every first call, so a decision id from a client complaint finds its trace id and every other line of that request. The decision id is the only attribute the app adds to a span (`screenwise.decision.id`, on whichever observation is current in the controller, so it may sit on a child of the HTTP server span in the same trace). No exporter is configured, so spans stay in the process.

Spans are not yet safe to export as they stand: the tracing bridge records a failed observation's exception message and stack trace on its span, and framework messages can quote input; server spans carry the request path, which for console routes includes lexicon draft ids. No hosting target with a collector is chosen yet, so T-039 left export off: `SpanExportTest` fails if an exporter library or an OTLP endpoint appears. The task that adds a collector first builds the span scrubber (drop exception events, status descriptions and console paths, proven by a marker test; T-037 follow-up 1), then changes that test.

Every trace starts in the app: incoming `traceparent`, `b3` and `X-B3-*` headers are ignored (`management.tracing.propagation.consume: []`), so a client cannot choose the trace id our logs carry or force sampling, and baggage is off, so nothing a client sends is forwarded to a provider. `redaction.spec.ts` proves the first.

## API tokens and limits

Client calls carry OAuth2 client-credentials JWTs, validated in the process (`screenwise.api.auth.*`, ADR 0010). Keys come from the issuer's JWKS endpoint (`jwk-set-uri`; Keycloak in prof-dev and prof-test): fetched at start-up (a failure logs `Token issuer keys not fetched at start-up` and calls are 401 until the keys arrive), cached and refreshed ahead in the background, kept through an issuer outage, and fetched on the request path only for a key id not seen before, rate limited and bounded by 2 s timeouts. The issuer is not part of readiness. Instead of `jwk-set-uri`, a PEM `public-key-location` can be configured. The service does not start without an issuer, audience and one key source.

- **Key rotation:** nothing to do when the issuer publishes the next key before signing with it (Keycloak does when a new key is added as active alongside the old one). With a PEM key, rotation is a new file and a restart, with 401s until both sides agree.
- **Issuer unreachable:** `Token issuer keys unavailable: <class>` at WARN; callers get 401 `invalid_token`, never an allowed call. Cached keys keep working through the outage for up to 50 minutes (ten times the 5-minute cache life); after that every call is 401 until the issuer is back.
- **401 or 403 for a client that should work:** 401 `invalid_token` is a token the service rejected (expired, wrong issuer or audience, no `client_id` claim, unknown key); the reason is deliberately not in the response, so decode the token and compare with the configuration. 403 `insufficient_scope` is a valid token without the call's scope (`03-api.md`).
- **Actuator:** only `/actuator/health/liveness` and `/readiness` are open; `info`, `prometheus` and the rest need a token with `screenwise.ops`, so the metrics scraper needs a client-credentials client of its own. Readiness reuses the Postgres extension check for 5 s.
- **Rate limits** (`screenwise.api.rate-limits`): a token bucket per client for each of screening, deep review and appeals (`appeal`, default a burst of 10 at 1 per second), per instance, so N instances allow a client N times the configured rate. `clients.<id>` overrides one client. Over the limit is 429 with `Retry-After`. The limiter holds at most 10,000 buckets; at the cap it drops full ones (which loses nothing) and refuses clients without a bucket if none is full, logging `Rate limiter holds ... active buckets`.
- **Body cap** (`screenwise.api.max-request-size`, 8 KB): over it is 413, whether declared in `Content-Length` or found while reading a chunked body. Two neighbours are Tomcat's: `server.max-http-request-header-size` (8 KB; a large JWT lives in a header, and typical ones are 1 to 2 KB) and `server.tomcat.max-swallow-size` (2 MB of a refused body drained before the connection closes). Behind the proxy, which refuses bodies over 16 KB (`deploy/staging/nginx.conf`), neither needs lowering.

## Connection pool

`spring.datasource.hikari.maximum-pool-size` is 10 and is logged at start-up (`Connection pool: 10 connections at most ...`). The decision writer takes one connection per batch, the health checks one, the console and decision lookups a few, and a snapshot reload one repeatable-read transaction. The version listener is not counted: it connects outside the pool with the same URL and credentials, so anything set under `spring.datasource.hikari.*` (for example `data-source-properties.sslmode`) never reaches it. Connection options such as `sslmode` go in the JDBC URL, where both see them. Raise the pool only if `HikariPool` logs connection timeouts under the console's load; the screening path never uses it.

## Decision partitions

`decision` is partitioned by UTC month (`decision_2026_09`, ...). There is no DEFAULT partition, by design (`docs/design/10-data-model.md`). Every instance creates this month's and next month's partitions at start-up and daily at 00:17 UTC (`screenwise.decisions.partition-schedule`); the SQL function `ensure_decision_partitions(date)` is safe to run from several instances at once, and by hand.

If `screenwise.partitions.failures` rises, the log line `Decision partitions for <day> not ensured: <exception class>` says when. Fix the database access, then run `select ensure_decision_partitions(current_date);` rather than waiting for the next run. A write into a missing month fails its whole batch (`screenwise.decisions.dropped{reason=write_failed}`).

### Detaching an old month

Nothing detaches partitions automatically. To archive a month, for example September 2025:

1. Make sure no retention or reporting job still needs it in place, and that its text is already hashed if retention is on (`select count(*) from decision_2025_09 where original_text_hashed_at is null;`).
2. Remove or archive its signals first: the foreign key from `decision_signal` refuses the detach while rows reference the partition. `create table decision_signal_2025_09 as select * from decision_signal where decision_created_at >= '2025-09-01 00:00+00' and decision_created_at < '2025-10-01 00:00+00';` then delete those rows.
3. `alter table decision detach partition decision_2025_09 concurrently;` (outside any `begin` block: `concurrently` cannot run in a transaction).
4. Archive the detached table (`pg_dump -t decision_2025_09 -t decision_signal_2025_09`), then drop both.

Review rows (`deep_review`, `human_review`, `review_queue_item`) carry `decision_id` without a key and are not touched; their own retention is not yet decided.

## Retention

`RetentionJob` replaces `decision.original_text` with `hmac-sha256:<hex>` once a decision is older than `screenwise.retention.period`, and sets `original_text_hashed_at`; it also clears `client_ref`, which clients may fill with identifiers (ADR 0011). In the same run it clears `review_queue_item.appeal_reason` on appeals queued before the cutoff (T-035), because that is what a user wrote. Verdicts, signals and `normalised_text` stay, and so do the queue items. It is off by default. To turn it on, set:

- `screenwise.retention.enabled=true`
- `screenwise.retention.period`, the period the information officer confirmed (for example `365d`); there is no default
- `SCREENWISE_RETENTION_SALT`, at least 32 random characters from the secret store. Never change it: hashes made under a different salt no longer match earlier ones.

Start-up fails if either is missing and logs `Decision text retention: original text hashed after <period>` when it is on. The job runs at 02:30 UTC (`screenwise.retention.schedule`) on every instance; `for update skip locked` shares the rows between them. Watch `screenwise.retention.hashed` and `screenwise.retention.failures` (`metrics.md`). After the first run on a long history, expect one long run; later runs handle a day's decisions.

What retention does not reach, for the information officer:

- `normalised_text` in the same row, kept by the owner's decision; it is close to what was typed.
- Backups, WAL and point-in-time archives, and replicas: they hold the original text until they age out, so their retention must not exceed the period.
- Old row versions until vacuum reclaims them.
- `exemplar.normalised_text` (open inbox question) and, once a real deep-review provider exists, `deep_review.output`, which may quote the text.

After retention, a deep review of the decision is refused with 409 (no one could judge the hash, and an answer about it must never read as ALLOW). The console queue still shows the hash as the text; a follow-up labels it.

## Audit log

`audit_log` is append-only: a trigger rejects UPDATE, DELETE and TRUNCATE whoever connects. The trigger stops the application and an operator's mistake; it does not stop the table's owner or a superuser, who can drop or disable it (a superuser also with `set session_replication_role = replica`). Both Compose stacks connect as the database superuser, which is fine for development only. In production, run Flyway as the owning role and the application as a separate role that is neither owner nor superuser, with INSERT and SELECT on `audit_log`. A follow-up task sets up that split.

