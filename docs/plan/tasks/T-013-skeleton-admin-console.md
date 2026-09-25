---
id: T-013
title: "Skeleton 4 of 6: admin console with login, review queue and lexicon add"
phase: 1
status: in_progress
owner: agent
model: opus
depends_on: [T-012]
human_gate: false
design_refs: [docs/design/11-feedback-admin.md, docs/adr/0004-admin-console-thymeleaf-htmx.md, docs/standards/security.md]
---

## Goal

The console exists, is reachable, and closes the feedback loop once: a reviewer clears an escalated item and an editor adds a lexicon term that changes the next screening result without a restart.

## Scope

- Spring Security form login with users from configuration for the `e2e` and dev profiles (`reviewer`, `lexicon_editor`); roles enforced per route; CSRF on, including HTMX requests (token in `hx-headers`).
- Thymeleaf layout plus HTMX vendored under `static/vendor/` with pinned versions and a note on licence.
- Pages: queue list (HTMX fragment, auto-refresh), queue item with Allow and Block actions writing `human_review` and an `exemplar` row, lexicon list and an add form that inserts a DRAFT row and, for the skeleton, activates it immediately with a version bump (two-person approval comes in Phase 2), audit-log rows for every action.
- Severe text blurred until clicked (a CSS class and a small script).
- Controllers thin; view models are records; no business rules in templates.

## Acceptance criteria

- [ ] Unit tests for the application services and for route authorisation (anonymous redirected, reviewer denied on lexicon add).
- [ ] Playwright browser specs: login, clear a queue item, add a term, then the API blocks that term and reports a higher lexicon version within 10 seconds.
- [ ] Every HTMX and form POST fails without a CSRF token (tested).
- [ ] `./scripts/verify.sh` passes.

## Plan

## Follow-ups
