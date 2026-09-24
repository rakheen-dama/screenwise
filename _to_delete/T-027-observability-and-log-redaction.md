---
id: T-027
title: Observability and log redaction
phase: 1
status: todo
owner: agent
model: opus
depends_on: [T-023]
human_gate: false
design_refs: [docs/design/12-measurement.md, docs/design/13-privacy-security.md]
---

## Goal

See what the service is doing per tier without ever leaking screened text.

## Scope

- Micrometer timers per pipeline stage, counters per verdict, category and reason code (bounded label sets), snapshot version gauges, cache hit rate.
- OpenTelemetry tracing with decision id as the only correlation attribute.
- Structured JSON logs. A guard that makes it hard to log text by accident: a `Redacted` wrapper type for screened text whose `toString` never reveals content.

## Acceptance criteria

- [ ] A test runs a screening request with a marker token and asserts the marker appears in no log line at INFO or above, no metric label and no span attribute.
- [ ] Dashboards-as-documentation: `docs/runbook/metrics.md` lists every metric and what a bad value means.

## Plan

## Follow-ups
