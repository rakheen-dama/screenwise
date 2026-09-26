---
id: T-042
title: "Two-person lexicon activation in the console"
phase: 1
status: in_progress
owner: agent
model: opus
depends_on: [T-015]
human_gate: false
design_refs: [docs/design/11-feedback-admin.md, docs/standards/security.md, docs/adr/0004-admin-console-thymeleaf-htmx.md]
---

## Goal

Close the skeleton's documented security exception: the console's one-step add-and-activate (off outside `e2e`) becomes a DRAFT that a second person activates, so the standard's two-person rule holds and the `e2e` switch goes away.

## Scope

**Delivered by the skeleton (T-013):** `LexiconEditor.addAndActivate` validates a term, inserts a DRAFT row and activates it in one transaction with a `lexicon_version` row whose summary says "activated without second approval (skeleton)" and whose `approved_by` is empty; it is refused unless `screenwise.console.lexicon.activate-immediately` is set (only `e2e` sets it); audit rows for create and activate; the lexicon list page; role rules in `ConsoleAccess`. `docs/standards/security.md` records the exception "until T-031"; this task is where it ends (from T-013 follow-up 4).

**Remaining:**

- Add creates a DRAFT only (`lexicon.create` audit row) and shows it in the list with its status.
- A drafts page for the `approver` role with Activate and Reject; activation by a user other than the creator, enforced in the store (`created_by` recorded on the entry; same user is refused with a fixed message), writes the entry ACTIVE, a `lexicon_version` row with `approved_by`, and `lexicon.activate` or `lexicon.reject` audit rows; the existing trigger notifies and the reloader swaps.
- Remove `LexiconConsoleProperties`, the `activate-immediately` switch and the `e2e` setting; the `e2e` profile gets a separate `approver` user (today `editor` holds both roles).
- `docs/standards/security.md`: the exception paragraph goes; `ConsoleAccess` gets the new route rule.

## Out of scope

- Replay and diff before activation, restricted-name editing, edits to existing entries, the OIDC login (Phase 2). If the human decides two-person activation itself can wait for Phase 2, this task moves there and the markers on `LexiconEditor` and `LexiconConsoleProperties` stay until then.

## Acceptance criteria

- [ ] Unit tests: add creates a DRAFT and no version; activation by a different user activates, bumps the version with `approved_by` and audits; activation by the creator is refused; reject leaves the entry inactive and audited; the store passes ids only.
- [ ] `e2e/tests/console/feedback-loop.spec.ts` updated: the editor adds a term and the API does not block it; the approver activates it and the API blocks it under a higher lexicon version within 10 seconds; the editor cannot activate their own draft (403 or a refused action, proven).
- [ ] The `activate-immediately` property no longer exists anywhere in the repository; `docs/standards/security.md` no longer lists the exception.
- [ ] The `SKELETON` markers on `LexiconEditor` and `LexiconConsoleProperties` are removed; `./scripts/verify.sh` and `./scripts/e2e.sh` pass.

## Plan

## Follow-ups
