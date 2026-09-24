---
id: T-037
title: Observability and log redaction
phase: 1
status: todo
owner: agent
model: opus
depends_on: [T-012, T-015]
human_gate: false
design_refs: [docs/design/12-measurement.md, docs/design/13-privacy-security.md]
---

## Goal

See what the service is doing per tier without ever leaking screened text.

## Scope

- Micrometer timers per pipeline stage, counters per verdict, category and reason code (bounded label sets), snapshot version gauges, cache hit rate.
- OpenTelemetry tracing with decision id as the only correlation attribute.
- Structured JSON logs (the `Redacted` wrapper exists from T-012; extend the guard to metrics labels and span attributes).

## Acceptance criteria

- [ ] A Playwright spec sends a marker token through `/v1/screen`, then greps the app container logs collected by `scripts/e2e.sh` and `/actuator/prometheus`, asserting the marker appears nowhere at INFO or above.
- [ ] Dashboards-as-documentation: `docs/runbook/metrics.md` lists every metric and what a bad value means.

## Plan

## Follow-ups
