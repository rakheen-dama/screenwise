---
id: T-035
title: "Decision current state, taxonomy and appeal endpoints"
phase: 1
status: in_progress
owner: agent
model: opus
depends_on: [T-033]
human_gate: false
design_refs: [docs/design/03-api.md, docs/design/10-data-model.md, docs/design/11-feedback-admin.md]
---

## Goal

The remaining Phase 1 endpoints: `GET /v1/decisions/{id}` reporting a decision's current state after deep and human review (a client that allowed a REVIEW provisionally polls it to learn the final outcome; owner's answer in `15-delivery-risks.md`), `GET /v1/taxonomy`, and `POST /v1/decisions/{id}/appeal` feeding the review queue.

## Scope

**Delivered by the skeleton (T-012):** `GET /v1/decisions/{id}` reads the writer's pending map, then the table, scoped to the calling client (another client's id is 404); after deep review the stored outcome is returned with `ESCALATED` and a rationale.

**Remaining:**

- Current state (the markers on `DecisionController` and `ReviewQueueService`; from T-013 follow-up 5): decisions are append-only (section 11), so the response derives the current outcome from the Tier 1 verdict, any `deep_review` row and any `human_review` row. Define the shape in `03-api.md` (recommended: `verdict` is the current outcome, `recommendedAction` becomes `NONE` once a human has decided, and an `outcome` object names the stage that produced it and when).
- `GET /v1/taxonomy`: categories, target groups and severities from the enums; an `ETag` from the content and `304` on `If-None-Match`; bearer token required like every `/v1` call.
- `POST /v1/decisions/{id}/appeal`: an optional bounded `reason` treated as screened text (`Redacted`, never logged); creates a `review_queue_item` with reason `APPEAL` for the client's own decision (another client's is 404); idempotent: a second appeal while one is open returns the same item and creates no row; appeals appear in the console queue with their reason.
- `docs/api/openapi.yaml` updated; `e2e/tests/api/openapi.spec.ts` still passes.

## Out of scope

- Webhooks and `mode=async` (Phase 2), a human-outcome notification (Phase 2), console handling of appeals beyond listing them (Phase 2).

## Acceptance criteria

- [ ] Unit contract tests for the derived current state (Tier 1 only, after deep review, after human review), the taxonomy `ETag`, and appeal creation, idempotence and tenant scoping.
- [ ] `e2e/tests/console/feedback-loop.spec.ts` extended: after the reviewer allows or blocks an escalated item, `GET /v1/decisions/{id}` as client A shows the human outcome with `recommendedAction: NONE`.
- [ ] `e2e/tests/api/decisions.spec.ts`: taxonomy with `ETag` and `304`; an appeal creates one queue row (checked with `sql`); a second appeal creates none; client B appealing client A's decision is 404.
- [ ] The `SKELETON` markers on `DecisionController` and `ReviewQueueService` are removed; `docs/design/03-api.md` and `docs/api/openapi.yaml` match; `./scripts/verify.sh` and `./scripts/e2e.sh` pass.

## Plan

## Follow-ups
