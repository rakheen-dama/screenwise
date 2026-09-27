# 0003. The first call runs entirely in-process against immutable snapshots

- Status: accepted (the decision-row queue is amended by [0011](0011-decision-writer-durability.md), proposed)
- Date: 2026-09-19
- Deciders: Rakheen (owner), Claude (design)

## Context

The first call has a p99 budget of 50 ms and must not fail because a dependency is slow.

## Options considered

1. **Query Postgres per request** for lexicon and similarity. Simple, always fresh; latency and availability tied to the database.
2. **In-memory immutable snapshot**, rebuilt on version change and swapped atomically; decisions written asynchronously.

## Decision

Option 2. Lexicon, restricted names, vocabulary, hot exemplars, policy and model load into an `EngineSnapshot`. Postgres `LISTEN/NOTIFY` triggers a rebuild; the swap is a single atomic reference update. Decision rows are written after the response through a durable queue. No network call sits on the first-call path.

## Consequences

Memory grows with lexicon and exemplar size and must be measured. There is a short window where instances run different versions; the response states which versions it used. Model inference runs in the JVM through ONNX Runtime when models arrive.

## How we would know this was wrong

Snapshot rebuilds take longer than the five-minute freshness target, or heap pressure affects p99.
