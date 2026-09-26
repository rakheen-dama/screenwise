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

**Decision: time the whole engine call, not each stage.** A stage observer in core would thread a callback through `EngineSnapshot.screen` (which T-026 is about to rewrite) for timings measured in microseconds, and T-038's JMH benchmarks already break the engine down by stage on a fixed corpus, where the numbers can be compared. In production the question is "is the engine or everything around it slow?", and one timer around `snapshot.screen` next to Boot's `http.server.requests` answers it. If the engine timer ever shows a problem that JMH does not reproduce, a stage observer can be proposed then.

1. **Dependencies** (Boot BOM): `micrometer-registry-prometheus`; `spring-boot-micrometer-tracing-opentelemetry` (Boot 4's tracing auto-configuration) with `micrometer-tracing-bridge-otel`. No OTLP exporter on the classpath, so nothing leaves the process (T-039 decides).
2. **`screening.ScreeningMetrics`** (package-private bean): all meters registered at construction, tag values from enums only:
   - `screenwise.screen.engine` timer (`text_type`), percentile histogram over 10 µs to 1 s (about 80 buckets).
   - `screenwise.screen.decisions` counter (`verdict`, `text_type`).
   - `screenwise.screen.reasons` counter (`reason`): one per reason code in a result.
   - `screenwise.screen.categories` counter (`category`) and `screenwise.screen.target_groups` counter (`target_group`): once per decision per distinct value among signals above `NONE`. Two counters, not a cross product, to keep series few (13 + 10, not 130+).
   - Snapshot gauges already exist (`screenwise.snapshot.age`, `.check.age`, `.lexicon.version`); the spec asserts them.
3. **`ScreeningService`** times `snapshot.screen`, records the result, and puts the decision id on the current observation as the high-cardinality key `screenwise.decision.id` (spans only, never a metric tag). Nothing else is added to spans.
4. **Tracing config:** trace and span ids in ECS log lines (verified in the spec); sampling left at Boot's default because nothing is exported.
5. **Tests (unit):**
   - `ScreeningMetricsTest`: counts per verdict, reason, category, target group; NONE-severity signals are not counted; duplicate categories count once.
   - `ScreeningServiceTest` (or extend the controller test): the decision id lands on the current observation, as high cardinality; the engine timer records.
   - `MetricsCatalogTest`: builds every metric-registering component against one `SimpleMeterRegistry` (test helpers `decision.DecisionMeters`, `screening.ScreeningMeters`); an ArchUnit check that the set of main classes depending on `MeterRegistry` is the covered set, so a new one fails until added; every tag key is on the allow-list and every tag value looks like an identifier; a fixture meter tagged `text` makes the check fail; the `screenwise.*` names equal the names in `docs/runbook/metrics.md`.
6. **e2e `tests/api/redaction.spec.ts`** (skipped outside prof-test): a unique marker (`zzmark` + random letters) is screened (REVIEW), deep-reviewed (ESCALATED), shown in and resolved from the console queue; then `docker logs prof-test-app` has no INFO/WARN/ERROR line containing it, `/actuator/prometheus` contains it nowhere, and shows the engine timer, verdict and reason counters and snapshot gauges; request log lines carry a trace id.
7. **Docs:** `docs/runbook/metrics.md` rows, labels and bad values; the engine-timer decision; tracing note in `operations.md` if it has a logging section.

Risks: Boot 4's module split (the Prometheus endpoint and tracing need the right modules, checked by the spec); ECS field names for trace ids (checked empirically); histogram buckets inflating the scrape (bounded).

## Follow-ups

1. **Span scrubber before any exporter (now in T-039's scope and acceptance criteria).** The OTel bridge records a failed observation's exception message and stack trace on its span (`OtelSpan.error`: `recordException`, status description), and framework or JDBC messages can quote input; console server spans carry lexicon draft ids in `http.url`. Before OTLP is switched on: a span filter or exporter wrapper that drops exception events, status descriptions and console paths, with a unit test that puts the fixture marker in an exception and proves it does not reach the exported span. Written up here rather than built now because nothing is exported and the scrubber must be proven against the exporter pipeline T-039 chooses (security review, finding 1).
2. **ECS field names.** Trace ids are written as `traceId` and `spanId` (Boot's MDC keys), not ECS's `trace.id` and `span.id`. If T-039's log backend expects ECS names, map them there.
3. **Version metrics after T-043.** Policy versions are per profile and profile names are data, and the model version is a string; neither fits an enum-tagged gauge today. Revisit when profiles are data.
4. **Phase 2 redaction.** Extend `redaction.spec.ts` to the real deep-review provider path (prompt, response, errors) when it lands.
5. **Exemplars.** The Prometheus registry attaches trace and span ids as exemplars on OpenMetrics scrapes; harmless while client trace ids are ignored, but T-036 should include the scrape format in its actuator lock-down.
