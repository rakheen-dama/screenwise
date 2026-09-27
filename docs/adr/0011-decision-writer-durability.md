# 0011. Decision records: an in-memory queue with back-pressure, derived ids for idempotency

- Status: accepted (owner, 2026-09-27: options 1 and a, 503 at capacity, the result cache kept, `client_ref` cleared by retention)
- Date: 2026-09-27
- Deciders: owner (2026-09-27)

## Context

The first call answers before its decision row exists (ADR 0003): the response is built from the engine result, and `DecisionWriter` inserts the row afterwards in batches. ADR 0003 and design section 14 promised "a durable queue in front". The skeleton (T-011) built a bounded in-memory queue that drops a decision when the queue is full, drops a whole batch when an insert fails, and loses everything queued when the process dies.

Four forces:

- **Volume.** Section 2 of `01-scope-requirements.md` puts launch at about 1,000 requests a day and the capacity target at 10 requests a second sustained and 50 in bursts. Throughput is not the constraint; durability is.
- **Records.** A decision row is the audit record of what was answered, and the key the review queue, deep review and the console hang from. Losing one means a client acted on an answer nobody can reproduce.
- **Orphans (T-012 follow-up 7).** Deep review reads a decision from the writer's pending map before its row lands. If the writer then drops it, `deep_review` and `review_queue_item` rows point at a decision that was never stored.
- **Idempotency.** `clientRef` plus normalised text should return the same decision (design section 3). There are at least two instances (section 14), and the hot path never reads the database, so an in-memory map of recent ids misses a retry that lands on the other instance. `decision` is partitioned by month, and a unique index on a partitioned table must include the partition key (`created_at`), so "one decision per `clientRef`" cannot be a unique index there.

## Options considered

1. **In-memory queue with back-pressure.** Keep the bounded queue. Retry failed writes instead of dropping them. When the queue is full, refuse new screening calls (503) rather than answer without a record. Nothing new to run. Loses what is queued if the process dies.
2. **Local durable spill.** Append each decision to a file journal before answering, and replay it on start. That survives a crash, but not the loss of the container's disk, which is what a crash in a container usually means, unless a persistent volume is added per instance. It also puts an fsync on the request path.
3. **External queue** (Kafka, Redis Streams, SQS). Durable across crashes. It is a new piece of infrastructure to run, secure and monitor, for 10 writes a second, and a network call on the request path, which the architecture rule forbids without its own exception.

For idempotency:

- **a. Derived decision id** (chosen). With a `clientRef`, the id is a hash of everything that determines the answer, so every instance gives a replay the same id without asking anyone. The writer keeps the first row.
- **b. A separate, unpartitioned `decision_ref` table with a real unique index.** The database enforces it, but it is a second table with its own pruning when partitions are dropped. It also still needs the id to be decided before the response, which brings back option a.
- **c. Tolerate duplicate rows.** Two rows with one id break `find` (it expects at most one) and the review-queue joins.

## Decision

1. **Option 1.** `DecisionWriter` keeps a bounded in-memory queue (`screenwise.decisions.queue-capacity`, 10,000 by default: about 17 minutes of a database outage at 10 requests a second, days at launch volume).
2. **Retries.** A batch that fails with a data-access error meaning "the database is not reachable or not answering" is retried, whole, with capped exponential backoff and jitter, for as long as the writer runs. Those errors are `DataAccessResourceFailureException` (which includes `CannotGetJdbcConnectionException`), `TransientDataAccessException`, `RecoverableDataAccessException` and `CannotCreateTransactionException`. Any other failure is retried one decision at a time; a decision that fails alone is dropped and counted (`reason=write_failed`), so one bad row cannot block the queue.
3. **Back-pressure.** When the queue is full, `POST /v1/screen` answers 503 problem details with `Retry-After`. The engine has run, but the answer is not given, so no client acts on a decision that has no record. While the process lives, an answered decision is either written or still queued.
4. **Stopping.** `stop()` drains with one total deadline, shorter than Spring's shutdown phase timeout. Whatever is still queued at the deadline, because the database is down, is dropped and counted (`reason=stopped`).
5. **Orphans.** Every pending decision carries a completion that ends WRITTEN or DROPPED. Deep review waits for it, bounded (5 s), before recording anything. A decision that is still not written answers 503; a dropped one answers 404. No review row can precede its decision row.
6. **Idempotency (option a).** When a request carries a `clientRef`, the decision id is a version 8 UUID made from a SHA-256 over:
   - the client id and the `clientRef`,
   - the normalised text, text type, policy profile, locale hint and sorted owner claims,
   - the lexicon, model and policy versions.

   The engine is deterministic, so the same inputs under the same versions give the same answer on any instance, before or after a restart. Within one instance a replay that is still pending is not queued twice. The writer inserts a decision with a `clientRef` only if no decision has its id: it takes `pg_advisory_xact_lock` on the id (ids sorted within a batch, against deadlock) and inserts where none exists. A skipped decision skips its signals too. `decision.client_ref` records the reference; the retention job clears it with the original text, because clients may put identifiers in it. Without a `clientRef` the id is random, as before.

   Semantics for clients: the same `clientRef` and normalised text under the same versions return the same decision id. Other text, or a version change in between, gives a new decision.
7. **Result cache.** A Caffeine cache, bounded by size and a short expiry, maps the engine's inputs to its result (design section 5.5). The key is:
   - the original text (signals carry spans into it, so the normalised text would store wrong evidence),
   - the text type, profile, locale hint and owner claims,
   - the three versions.

   A version change makes old entries unreachable. A hit still makes a new decision id and row: one call, one decision, which is what the queue, the console and the audit trail count.
8. **Reads during an outage.** A data-access failure while serving an API call is 503 problem details, never 404 or 500. Pooled connections have a socket timeout, so a database that stops answering fails a query instead of hanging it. The version listener connects outside the pool and is not affected.

This amends ADR 0003's sentence "decision rows are written after the response through a durable queue" to "through an in-memory queue with back-pressure (ADR 0011)".

## Consequences

- No new infrastructure. The request path still never waits on the database.
- **Loss is bounded and visible.** What is queued when the process dies (kill, OOM, host failure) is lost; the queue depth gauge says how much that could be. Idempotent clients recover their own records: a replay after the crash writes the decision again, under the same id.
- **Availability during a long outage is traded for complete records.** Past the queue window, screening calls fail with 503 until the database is back. Answer-and-drop (the skeleton's behaviour) is a one-line change if the owner prefers availability.
- A replay can land on an instance that has not written the first decision yet; it derives the same id and either writes it or is skipped, so nothing is duplicated. A fresh id is still visible only on the instance that made it until its row lands (usually well under a second); a GET or deep review on another instance answers 404 in that window. This was already true and is not made worse.
- The advisory lock and the "insert where none exists" check cost one index probe per partition per `clientRef` decision, negligible at 10 a second.
- Derived ids are predictable to anyone who knows the client, reference and text. Tenancy is enforced on every read (another client's decision is 404), so predicting an id grants no access. An id does confirm a guess: whoever sees a decision id (a trace attribute, a debug log line, a console URL) and knows the client and reference can test candidate texts against it. That is accepted, because the database keeps `normalised_text` readable anyway; if trace or log readers ever have wider access than database readers, key the hash with a secret (an HMAC), at the cost of breaking idempotency across a key rotation.

## How we would know this was wrong

- `screenwise.decisions.dropped{reason=stopped}` or unexplained gaps in decision ids after restarts show that crash loss matters more than assumed; then a spill or an external queue earns its cost.
- 503s from a full queue during routine database maintenance mean the queue window is too short for how the database is run.
- Idempotent replays that return different verdicts under the same id would mean the engine is not deterministic for equal inputs, which is a bug in its own right.
