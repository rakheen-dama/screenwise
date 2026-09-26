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

- [x] Unit tests: add creates a DRAFT and no version; activation by a different user activates, bumps the version with `approved_by` and audits; activation by the creator is refused; reject leaves the entry inactive and audited; the store passes ids only.
- [x] `e2e/tests/console/feedback-loop.spec.ts` updated: the editor adds a term and the API does not block it; the approver activates it and the API blocks it under a higher lexicon version within 10 seconds; the editor cannot activate their own draft (403 or a refused action, proven).
- [x] The `activate-immediately` property no longer exists anywhere in the repository; `docs/standards/security.md` no longer lists the exception.
- [x] The `SKELETON` markers on `LexiconEditor` and `LexiconConsoleProperties` are removed; `./scripts/verify.sh` and `./scripts/e2e.sh` pass.

## Plan

**Shape.** Add becomes draft-only; a second person activates or rejects from a drafts page. The creator rule lives in the store, which is the only place that knows who created the row.

1. **Schema:** migration `V202609261000__lexicon_entry_created_by.sql` adds `created_by text` (nullable) to `lexicon_entry`. Console adds set it; seeded rows leave it null and count as "not created in the console" (the seed PR was their first person), so an approver may activate them.
2. **Store (`LexiconEditStore`, `JdbcLexiconEditStore`):** `add(NewTerm, editor)` inserts DRAFT with `created_by`, audits `lexicon.create`, no version. `activate(id, approver)` under the version lock: `select ... for update` the row; refused (typed `LexiconEditor.Refused`) if absent or not DRAFT ("This entry is not a draft.") or `created_by = approver` (fixed message `LexiconEditor.OWN_DRAFT`); else UPDATE to ACTIVE, `insert into lexicon_version (version, created_by, approved_by, change_summary)` with the entry's creator (or `seed`) and the approver, audit `lexicon.activate` with the version. `reject(id, approver)`: same checks except the creator rule; UPDATE to RETIRED (the row keeps its id, as `EntryStatus.RETIRED` promises; no version, the engine never saw it); audit `lexicon.reject`. `drafts()` lists DRAFT rows oldest first with `created_by`. The store receives ids and usernames only (acceptance criterion); the audit map is built from the row read inside the transaction.
3. **Service (`LexiconEditor`):** `add(Form, editor) -> Added(id)`, `activate(id, approver) -> Activated(id, version)`, `reject(id, approver)`, `drafts()`. `LexiconConsoleProperties`, `SWITCHED_OFF` and `activateImmediately` go. `Entry` gains `createdBy` (nullable, shown on the drafts page). Both `SKELETON` markers go.
4. **Routes (`ConsoleAccess`):** `/admin/lexicon/drafts/**` requires `approver`, placed before the `lexicon_editor` rule. `LexiconController`: `GET /admin/lexicon/drafts`, `POST /admin/lexicon/drafts/{id}/activate`, `POST .../reject`; plain forms (Thymeleaf adds the CSRF field), redirect with a flash on success, re-render with 409 and the message on `Refused` (mirrors the add form's 400). Home page gets a "Lexicon drafts" link for approvers.
5. **Templates:** `lexicon-drafts.html` (rows `data-testid="draft-<id>"`, buttons Activate and Reject, error `data-testid="drafts-error"`, notices `draft-activated` / `draft-rejected`); `lexicon.html` flash says the entry is a draft awaiting an approver; `lexicon-new.html` copy and button ("Save as draft").
6. **e2e profile:** `editor` keeps `lexicon_editor` only; new user `approver` with `approver` and `lexicon_editor`, so the spec can prove both the route rule (editor gets 403 on the drafts page) and the store rule (the approver drafts a term and is refused when activating it). `activate-immediately` removed from `application-e2e.yml`, `application.yml`, `docs/runbook/prerequisites.md`; the exception paragraph leaves `docs/standards/security.md`.
7. **Tests:** `LexiconEditorTest` (add stores a draft and returns no version; activate/reject delegate with ids only; validation unchanged), `JdbcLexiconEditStoreTest` (order of lock, select, update, version insert with `approved_by`, audit; own draft refused before any update; not-a-draft refused; reject writes RETIRED and no version), `LexiconControllerTest` (drafts page, activate redirect with flash, refused re-renders 409, reject), `ConsoleAccessTest` (approver and editor split), `ConsoleControllerTest` (approver link). `e2e/tests/console/feedback-loop.spec.ts`: editor adds (API still not BLOCK, version unchanged); approver activates (BLOCK within 10 s, higher version, `lexicon_version.approved_by = approver`, audit rows); approver refused on own draft with the entry still DRAFT; editor 403 on the drafts page; reject leaves RETIRED with a `lexicon.reject` audit row; CSRF spec covers the activate route.

**Risks.** Two approvers racing on one draft: the `for update` read under the version lock makes the second see ACTIVE and get "not a draft". Seeded DRAFT rows have no creator: documented, allowed. Ids from the path go to parameterised SQL only and nothing is written for an unknown id.

## Follow-ups

1. **T-031 (importer):** the seed upsert sets `status = excluded.status`, so re-importing a CSV row that an approver activated in the console (a seeded DRAFT) puts it back to DRAFT, and it never writes `created_by`. The importer should either skip rows the console has decided on or treat the CSV as the source of truth and say so. It should also record a creator for imported DRAFT rows if the inbox answer is E, so that the store's rule covers them (security review).
2. **Console OIDC task (T-013 follow-up 1):** the creator rule compares `lexicon_entry.created_by` with `Principal.getName()`. When logins move to OIDC the comparison must use a stable subject, and existing rows need a mapping or a cut-over note.
3. **T-030:** `lexicon_entry.created_by` gets whatever constraint the answer to the inbox question implies (nullable stays, since seeded rows have none); `lexicon_version` gets `check (approved_by is null or approved_by <> created_by)`, a cheap database backstop for the store's rule, which is the only place it lives today (security review).
4. **Design 11 replay (Phase 2):** the replay-and-diff check goes in front of `LexiconEditor.activate`; the drafts page is where it will show.
5. **Inbox (non-blocking):** whether production approvers may also draft, and whether `created_by` needs a privacy rule (filed 2026-09-26).
