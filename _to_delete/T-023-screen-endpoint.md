---
id: T-023
title: POST /v1/screen with validation, problem details and OpenAPI
phase: 1
status: todo
owner: agent
model: opus
depends_on: [T-021]
human_gate: false
design_refs: [docs/design/03-api.md]
---

## Goal

The synchronous first call, exactly as the API design specifies.

## Scope

- Request and response DTOs matching section 4; mapping from `ScreeningResult`; `versions`, `reasonCodes`, `recommendedAction`.
- Validation: text present, length cap in code points, known `textType`, known profile; RFC 9457 problem details for every error.
- OpenAPI document generated and committed or served; examples use synthetic tokens.
- Turn the app module's coverage gate on (`jacoco.check.skip` false).

## Out of scope

- Persistence, cache, idempotency (T-024). Authentication (T-026).

## Acceptance criteria

- [ ] Contract tests for success, each validation failure and unknown profile.
- [ ] A test proves no response body ever contains matched terms, entry ids or the input text.
- [ ] Controller contains no business logic; ArchUnit rule still green.
- [ ] App coverage gate on and met.

## Plan

## Follow-ups
