# Metrics

Every metric the app registers, with its tags and what a bad value means. T-037 adds a test that compares this list with the registry, and the request-path metrics; T-034 adds the writer's durability metrics. Names follow Micrometer's dotted form; Prometheus renders `screenwise.snapshot.age` as `screenwise_snapshot_age_seconds`.

| Metric | Type | Tags | Meaning | Bad value |
| --- | --- | --- | --- | --- |
| `screenwise.decisions.written` | counter | | Decisions committed to the database | Flat while `/v1/screen` is busy: the writer is stuck |
| `screenwise.decisions.dropped` | counter | `reason` = `queue_full`, `write_failed`, `stopped` | Decisions lost before they were stored | Any rise; `queue_full` means the database cannot keep up |
| `screenwise.decisions.write.lag` | timer | | Submit to commit | Growing: the database is slow or away |
| `screenwise.decisions.queue.depth` | gauge | | Decisions waiting to be written | Near `screenwise.decisions.queue-capacity` |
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
