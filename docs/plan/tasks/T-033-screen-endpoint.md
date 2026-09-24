---
id: T-033
title: "Screen endpoint completion: full contract, locale hint, OpenAPI, contract tests"
phase: 1
status: todo
owner: agent
model: opus
depends_on: [T-012, T-026]
human_gate: false
design_refs: [docs/design/03-api.md]
---

## Goal

The skeleton endpoint (T-012) becomes the documented contract in `docs/design/03-api.md`, backed by the complete engine.

## Scope

- Full response: per-category scores, severities, confidence, `recommendedAction`, reason codes for every rule.
- `localeHint` as a weighting feature only; `textType` handling; problem details for every error class.
- OpenAPI polished and committed (`docs/api/openapi.yaml`), examples synthetic, checked in CI against the served document.

## Acceptance criteria

- [ ] Unit contract tests for every field and error; a test proves no response contains matched terms, entry ids or the input text.
- [ ] Playwright API spec extended to assert the full response shape for each golden item.
- [ ] Controller has no business logic (ArchUnit).

## Plan

## Follow-ups
