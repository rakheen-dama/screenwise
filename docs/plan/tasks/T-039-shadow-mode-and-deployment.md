---
id: T-039
title: Shadow mode, production image hardening and runtime configuration
phase: 1
status: in_progress
owner: agent
model: opus
depends_on: [T-036, T-037, T-038]
human_gate: true
design_refs: [docs/design/14-stack-deployment.md, docs/design/15-delivery-risks.md, docs/standards/security.md]
---

## Goal

Something a first client can call in shadow mode, deployed the same way every time.

## Scope

**Delivered by the skeleton (T-014):** a working multi-stage `Dockerfile` (base images pinned by digest, dependencies in their own layer, non-root uid, java as PID 1, graceful shutdown), Dependabot for the docker ecosystem, `prof-test` and the CI `e2e` job.

**Remaining:**

- Image scanning in CI (an action pinned by SHA) that scans the image's jars, so it also watches BOM versions overridden by property such as `tomcat.version` (from T-001 follow-up 6; `security.md` says CI scanning stays on); an SBOM produced at build. Edits under `.github/` need an interactive session.
- Resource limits and JVM flags; health, readiness and liveness probes documented, including the empty-lexicon readiness rule (T-031) and DEGRADED (T-032).
- Behind a TLS-terminating proxy (from T-013 follow-up 8): `server.servlet.session.cookie.secure: true`, `server.forward-headers-strategy`, and HSTS, in the production-like configuration only.
- Console in shadow mode: the security standard requires OIDC console login, and login throttling and an absolute session lifetime are preconditions for exposing `/admin` beyond prof-dev (T-013 follow-ups 1, 2, 6 and 10). Those are Phase 2, because shadow mode needs no reviewer action: the client ignores verdicts, and the queue may wait. So the shadow deployment configures no console users and the proxy does not route `/admin`. Record this in the runbook; the human confirms it at the gate.
- Configuration reference: every property, environment variable, default and safe range (pool size, rate limits, retention off, cache size, `allow-empty-lexicon`).
- Shadow-mode notes for clients: call, ignore the verdict, keep the decision id, how results are compared later.
- `docs/runbook/deploy.md` and `docs/runbook/operations.md`: start-up, import, reload, rollback of a lexicon version (re-import the previous files) and a policy version, what to do when readiness fails.
- `docker-compose.staging.yml` (`prof-staging`, its own port offset and container prefix, added to ADR 0007's list): production-like settings, no `e2e` profile, credentials from the environment, no seed. The full suite depends on the `e2e` profile's fixtures, so against `prof-staging` only `@smoke` and a new `@staging` spec (credentials from the environment) run.
- Hosting target is a human decision; raise it in the inbox if unanswered. If the CI `e2e` job has grown slow, cache the image build across runs (from T-014 follow-up).
- Span export (from T-037 follow-up 1): no span exporter (OTLP or other) is enabled until a span scrubber drops exception events, status descriptions and console paths, proven by a unit test that puts the fixture marker in an exception. Build the scrubber here if the hosting target has a collector; otherwise leave export off.

## Out of scope

- Console OIDC, throttling and session cap (Phase 2), multi-instance rate limiting, a real LLM provider (Phase 2).

## Acceptance criteria

- [ ] The image builds and is scanned in CI; a critical advisory fails the job (shown once with a deliberately old base digest in the PR, then fixed).
- [ ] `prof-staging` starts with production-like settings; `@smoke` and the `@staging` spec pass with `E2E_BASE_URL` pointed at it; the `@staging` spec proves the `Secure` cookie flag and HSTS behind the forwarded-proto header and that `/admin` is not reachable through the proxy.
- [ ] The configuration reference lists every property the app binds (checked by a test over the `@ConfigurationProperties` classes).
- [ ] No span exporter is enabled unless the T-037 follow-up 1 scrubber is in and its marker test passes.
- [ ] Runbooks reviewed by a human, who also confirms the shadow-mode console decision (this is the gate).

## Plan

## Follow-ups
