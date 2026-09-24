---
id: T-035
title: Decision lookup, taxonomy and appeal endpoints
phase: 1
status: todo
owner: agent
model: opus
depends_on: [T-033]
human_gate: false
design_refs: [docs/design/03-api.md]
---

## Goal

The remaining Phase 1 endpoints: `GET /v1/taxonomy`, `POST /v1/decisions/{id}/appeal`, and completion of `GET /v1/decisions/{id}` from the skeleton.

## Acceptance criteria

- [ ] Decision lookup works before and after the row lands in the database (queue-backed read), scoped to the calling client.
- [ ] Taxonomy endpoint reflects the enums and is cacheable with an ETag.
- [ ] Appeals are stored for the Phase 2 queue and are idempotent.
- [ ] Unit contract tests, Playwright API spec and OpenAPI updated.

## Plan

## Follow-ups
