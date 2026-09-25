---
id: T-012
title: "Skeleton 3 of 6: screen, decision and deep-review endpoints with a fake provider"
phase: 1
status: in_progress
owner: agent
model: opus
depends_on: [T-011]
human_gate: false
design_refs: [docs/design/03-api.md, docs/design/06-deep-review.md, docs/adr/0005-deep-review-anthropic-spring-ai.md]
---

## Goal

The three calls a client makes, wired to the real engine and store, with the deep-review seam in place behind a fake provider.

## Scope

- `POST /v1/screen`: validation (text present, code-point cap, known text type and profile), engine call, cache, async write, response exactly as `docs/design/03-api.md`. RFC 9457 problem details.
- `GET /v1/decisions/{id}`: from the writer's pending map or the table, scoped to the client.
- `POST /v1/decisions/{id}/deep-review`: `DeepReviewProvider` interface; `FakeDeepReviewProvider` returns ESCALATED and inserts a `review_queue_item`. The real Anthropic provider comes in Phase 2.
- Authentication skeleton: a static bearer token per client from configuration (`screenwise.clients[]`), mapped to `client_id`. OAuth2 replaces it in T-036.
- `Redacted` wrapper for screened text so it cannot be logged by accident; the structured JSON log layout.
- OpenAPI document served at `/v3/api-docs` with synthetic examples.
- Turn the app coverage gate on.
- Record the p99 of `POST /v1/screen` with `node e2e/load/p99.mjs` (1,000 sequential requests against `prof-test`, `KEEP_STACK=1 ./scripts/e2e.sh --grep @smoke` first) in `PROGRESS.md`; T-014 could only measure a stand-in endpoint.

## Acceptance criteria

- [ ] Unit tests (MockMvc or `RestTestClient` with the engine and repositories faked) for success, each validation error, unknown decision, wrong client, and that no response contains matched terms or the input text.
- [ ] A Playwright API spec `e2e/tests/api/screen.spec.ts` covers the four golden items and a deep-review escalation against `prof-test` (lands with T-014's project; write it here, it runs there).
- [ ] App coverage gate on and met; `./scripts/verify.sh` passes.

## Plan

## Follow-ups
