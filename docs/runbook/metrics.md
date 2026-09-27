# Metrics

Every metric the app registers, with its tags and what a bad value means. `MetricsCatalogTest` compares this table with the registry, names and tag keys both, so a metric added without a row here fails the build; T-034 adds the writer's durability metrics and the cache hit rate. Names follow Micrometer's dotted form; Prometheus renders `screenwise.snapshot.age` as `screenwise_snapshot_age_seconds` and a counter with a `_total` suffix. Scrape at `/actuator/prometheus` where a profile exposes it (the `e2e` profile does), with a token carrying `screenwise.ops`; the text and OpenMetrics formats alike (`operations.md`, API tokens and limits).

Tag values come from enums or fixed strings only, never from a request: the test holds tag keys to an allow-list (`category`, `reason`, `stage`, `target_group`, `text_type`, `verdict`). In the Tags column, keys are separated by semicolons.

Spring Boot's own meters (`http.server.requests`, `jvm.*`, `hikaricp.*`, `process.*` and the like) are not listed; their tags are Boot's (`http.server.requests` uses the route template, never the path, so a decision id does not become a label). `http.server.requests` for `uri="/v1/screen"` is the first call's latency as the client sees it, minus the network; `screenwise.screen.engine` is the part of it spent in the engine.

| Metric | Type | Tags | Meaning | Bad value |
| --- | --- | --- | --- | --- |
| `screenwise.screen.engine` | timer (histogram) | `text_type` | Time in the engine for one first call: normalise, match, score, decide | p99 approaching the 50 ms first-call budget, or a step up after a snapshot swap: a new lexicon or vocabulary made the engine slower. Compare with T-038's benchmark before blaming the engine |
| `screenwise.screen.decisions` | counter | `verdict`; `text_type` | First-call decisions by verdict | REVIEW share above 10%: single-call resolution is below target (design section 13); a jump after an activation points at the new data |
| `screenwise.screen.reasons` | counter | `reason` | Reason codes on first-call decisions, one count per code | `UNCERTAIN` rising: benign coverage is thin for current traffic (vocabulary work); `RESTRICTED_NAME`, `LEXICON_SEVERE` or `LEXICON_NEAR_MISS` bursts from one client: probing (design section 14, abuse) |
| `screenwise.screen.categories` | counter | `category` | Decisions with at least one signal above `NONE` in the category, once per decision | A category silent for days while it has active terms, or one surging after an activation: check the data change |
| `screenwise.screen.target_groups` | counter | `target_group` | Decisions with at least one signal above `NONE` aimed at the group, once per decision | A surge for one group: a campaign or a bad term; look at the queue |
| `screenwise.result.cache.hits` | counter | | First calls answered from the result cache (design section 5.5); the hit rate is hits over hits plus misses | Only relative: a hit rate that falls to zero after every activation is expected (versions are in the key) |
| `screenwise.result.cache.misses` | counter | | First calls the engine screened | |
| `screenwise.result.cache.size` | gauge | | Results held, at most `screenwise.result-cache.maximum-size` | Pinned at the maximum with a low hit rate: the cache is churning; shrink it or leave it |
| `screenwise.decisions.written` | counter | | Decisions committed to the database | Flat while `/v1/screen` is busy: the writer is stuck |
| `screenwise.decisions.dropped` | counter | `reason` = `queue_full`, `write_failed`, `stopped` | Decisions not stored (ADR 0011). `queue_full`: refused, and the call answered 503, so the client holds no answer; `write_failed`: a decision the database rejected on its own; `stopped`: queued at shutdown and not written within `stop-timeout` | `queue_full`: the database has been away longer than the queue window and clients are getting 503; `write_failed` or `stopped`: records are missing, investigate |
| `screenwise.decisions.write.retries` | counter | | Retries of a batch while the database was unreachable, one per wait | Rising: the database is away; decisions queue meanwhile (watch the depth) |
| `screenwise.decisions.write.lag` | timer | | Submit to commit | Growing: the database is slow or away |
| `screenwise.decisions.queue.depth` | gauge | | Decisions waiting to be written; lost if the process dies | Near `screenwise.decisions.queue-capacity`: screening is about to answer 503 |
| `screenwise.partitions.failures` | counter | | Daily runs that could not ensure this and next month's `decision` partitions | Any rise: fix before month end or the writer's batches fail. See `operations.md` |
| `screenwise.retention.hashed` | counter | | Decision texts replaced by their salted hash | Flat for days while retention is on and decisions age past the period |
| `screenwise.retention.failures` | counter | | Retention runs that stopped on an error | Any rise: text is being kept past the period |
| `screenwise.snapshot.reloads` | counter | | Snapshots built and swapped in since start | Flat after an activation the others reloaded: this instance missed it |
| `screenwise.snapshot.reload.failures` | counter | `stage` = `check`, `load`, `build` | Reload attempts that failed, by where | `check`: the database is away; `load`: a row cannot be mapped or the read failed; `build`: the engine rejected the data set. See `operations.md` |
| `screenwise.snapshot.reload.duration` | timer | | Load, build and swap of a successful reload | Approaching the five-minute freshness target (ADR 0003) |
| `screenwise.snapshot.age` | gauge (seconds) | | Since the served snapshot was loaded | Only relative to other instances: one far behind missed a reload |
| `screenwise.snapshot.check.age` | gauge (seconds) | | Since the database's version was last read successfully | Above three poll intervals: the instance cannot reach the database |
| `screenwise.snapshot.lexicon.version` | gauge | | Lexicon version the engine serves | Differs between instances for longer than a poll interval |
| `screenwise.snapshot.listener.reconnects` | counter | | Listener connections that failed or were lost | Rising while the database is healthy: idle connections are being dropped between the instance and the database |
