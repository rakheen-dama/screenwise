---
id: T-037
title: Observability and log redaction
phase: 1
status: in_progress
owner: agent
model: opus
depends_on: [T-015]
human_gate: false
design_refs: [docs/design/12-measurement.md, docs/design/13-privacy-security.md, docs/standards/security.md]
---

## Goal

See what the service is doing per tier without ever leaking screened text, and prove the Phase 1 exit criterion: no screened text in logs at INFO or above, shown by a Playwright spec over the real app log.

## Scope

**Delivered by the skeleton (T-011, T-012):** ECS JSON logs; `Redacted` (prints a code-point count, refuses JSON serialisation); exceptions logged by class only; writer metrics (`screenwise.decisions.*`); the `e2e` profile logs at DEBUG and `scripts/e2e.sh` collects the app log into `e2e/output/app.log`. The `e2e` profile exposes `prometheus` on the actuator, but no Prometheus registry is on the classpath yet.

**Remaining:**

- `micrometer-registry-prometheus` (Boot BOM) so `/actuator/prometheus` exists.
- Timers per pipeline stage. Core stays pure: add a small observer interface in core with a no-op default (stage name and elapsed nanoseconds) that the app implements with Micrometer, or time only the whole engine call if the observer costs more than it tells; decide and say why.
- Counters per verdict, category, target group and reason code, with label values from enums only; snapshot version and age gauges; the cache hit rate is T-034's metric (whichever task lands second adds the line to `metrics.md`).
- Tracing: Micrometer Tracing (`micrometer-tracing-bridge-otel`, Boot BOM) so trace and span ids appear in the log lines; the OTLP exporter stays off by default and is configured in T-039 only if the hosting target has a collector. The decision id is the only correlation attribute on a span; never text.
- A unit test over the registered meters asserting every tag key is on an allow-list, so no metric can grow a text label by accident.
- `docs/runbook/metrics.md`: every metric, its labels and what a bad value means.

## Out of scope

- The `SKELETON` scan for the app (T-041; from T-012 follow-up 5), dashboards and alerting (deployment, T-039), the LLM tier's metrics (Phase 2).

## Acceptance criteria

- [ ] `e2e/tests/api/redaction.spec.ts` (skipped outside prof-test): sends a unique synthetic marker token through `/v1/screen`, deep review and the console queue, then reads the container log (`docker logs prof-test-app`) and asserts that no line with `log.level` INFO, WARN or ERROR contains the marker; scrapes `/actuator/prometheus` (authenticated if T-036 has landed) and asserts the marker appears in no label.
- [ ] Per-stage or whole-engine timers, verdict and reason-code counters and the snapshot gauges are visible on `/actuator/prometheus` in the same spec.
- [ ] The tag-key allow-list test passes and fails when a meter with a free-text tag is registered (fixture in the test).
- [ ] `docs/runbook/metrics.md` lists every metric the app registers, checked by a test that compares the registry with the document.
- [ ] `./scripts/verify.sh` and `./scripts/e2e.sh` pass.

## Plan

## Follow-ups
