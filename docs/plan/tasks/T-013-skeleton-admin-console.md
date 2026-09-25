---
id: T-013
title: "Skeleton 4 of 6: admin console with login, review queue and lexicon add"
phase: 1
status: done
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

- [x] Unit tests for the application services and for route authorisation (anonymous redirected, reviewer denied on lexicon add). The decisions are unit-tested (`ConsoleAccessTest`, `ReviewQueueServiceTest`, `LexiconEditorTest`); the redirect and the 403 themselves are proven by Playwright.
- [x] Playwright browser specs: login, clear a queue item, add a term, then the API blocks that term and reports a higher lexicon version within 10 seconds.
- [x] Every HTMX and form POST fails without a CSRF token (tested).
- [x] `./scripts/verify.sh` passes.

## Plan

**Dependencies:** `spring-boot-starter-security` and `spring-boot-starter-thymeleaf`, both managed by the Boot BOM (Spring Security 7.1.1, Thymeleaf 3.1.5). No thymeleaf-extras: templates get roles from the model. htmx 2.0.11 is vendored at `static/vendor/htmx/2.0.11/htmx.min.js`. Its licence is 0BSD; the integrity is checked against the npm registry sha512, and a README next to it records the version, licence and hash.

**`security`**
- `ConsoleUserProperties` (`screenwise.console.users[]`: username, password, roles). The password is in Spring's `{id}` format (`{noop}` in the e2e profile, `{bcrypt}` anywhere real). Roles must be from the design set: reviewer, lexicon_editor, legal_editor, approver, auditor. Validated at start-up. None by default, so no one can sign in.
- There is no `application-dev.yml` with committed passwords. Dev sets users through the environment (documented).
- `SecurityConfiguration` has three `SecurityFilterChain`s, deny by default:
  1. API (`/v1/**`, `/actuator/**`, `/v3/api-docs/**`):
     - Spring Security permits, CSRF off (bearer, no cookies), stateless;
     - `BearerTokenFilter` still authenticates `/v1`;
     - actuator lock-down stays with T-036.
  2. Console (`/admin/**`, `/vendor/**`):
     - form login at `/admin/login`, logout by POST;
     - CSRF on (session repository; Thymeleaf adds the hidden field to `th:action` forms; `console.js` copies the token from a `<meta>` into every htmx request header);
     - authorisation through one `ConsoleAccess` `AuthorizationManager`.
  3. Everything else: `denyAll`, except `/error`.
- `ConsoleAccess` is a first-match rule table:
  - login, assets and `/error` for everyone;
  - `/admin/queue/**` needs ROLE_reviewer;
  - `/admin/lexicon/**` needs ROLE_lexicon_editor;
  - `/admin` and `/admin/` need any authenticated user;
  - anything else under `/admin` is denied.
  It is a plain class, so unit tests call it directly (testing-strategy: custom security components are called directly). The filter chain behaviour (redirect to login, 403, CSRF) is proven by Playwright (ADR 0007).
- `ProblemDetailsAdvice` stays global. Scoping it to `@RestController` drops errors raised before a handler is chosen (the 415 detail would echo the `Content-Type` again, caught by `ScreenControllerTest`). A console error therefore renders as problem JSON, which is safe, just plain.

**`admin`**
- `ConsoleController` serves home (`/admin`) and login.
- `QueueController`:
  - `/admin/queue` is the page;
  - `/admin/queue/items` is an htmx fragment that refreshes every 5 s;
  - `POST /admin/queue/{itemId}/{allow|block}` returns an empty fragment, so htmx removes the row.
- `ReviewQueueService`:
  - `open()` lists OPEN items with their decision's text, client and a `severe` flag (any SEVERE signal);
  - `resolve(itemId, verdict, reviewer)` runs in one transaction: `human_review`, then an `exemplar` (the decision's normalised text, final verdict, source review), then the item set DONE, then an audit row. An unknown or closed item is 404; a decision not yet stored is 409.
- `ReviewQueueRepository` and `JdbcReviewQueueRepository`.
- **Cross-tenant by design:** a reviewer serves every client, so console queue queries are not filtered by `client_id`. The id written to `human_review` and `exemplar` comes from the stored queue row, never from the request. This is documented in `screenwise-app/CLAUDE.md` as the console exception.
- View models are records (`QueueRow`, `LexiconRow`, `NewTermForm`).
- Templates: `layout`, `login`, `home`, `queue`, `queue-items` (fragment), `lexicon`, `lexicon-new`. Every element a spec uses carries a `data-testid`. SEVERE text gets `class="severe"`, which is blurred until clicked (`console.css`, `console.js`, no inline script).

**`lexicon`**
- `LexiconEditor.addAndActivate(NewTerm, editor)` validates:
  - the term is 1 to 100 code points, lower-cased with `Locale.ROOT`, with no control characters;
  - languages have the data format's shape;
  - category and severity are known, and HATE_SPEECH needs a target group.
- Then one transaction: lock `lexicon_version`; next id `LEX-<first language>-<n>`; insert a DRAFT row; audit `lexicon.create`; set it ACTIVE; audit `lexicon.activate`; insert a new `lexicon_version` (created and approved by the editor, and the summary names the entry id). The existing trigger NOTIFYs, and the T-011 reloader swaps the snapshot within seconds.
- Match mode is WHOLE_WORD with fuzzy tolerance 0; provenance is `console:<user>`.
- `LexiconEditStore` and its JDBC version; a list query for the lexicon page.

**`platform`**: `AuditLog.record(actor, action, entity, after)` with JSON built by Jackson, joining the caller's transaction.

**Tests**
- Unit:
  - `ConsoleAccess` rule table: anonymous denied on queue and lexicon, reviewer denied on `/admin/lexicon/new`, editor allowed, login and assets open, unknown `/admin/x` denied;
  - `ConsoleUserProperties` validation;
  - `ReviewQueueService` and `LexiconEditor` with fake stores: validation, verdicts, 404 and 409, audit calls, and ids reaching the repository;
  - JDBC repositories with a mocked `JdbcClient`: parameters and the audit in the transaction;
  - controllers with standalone MockMvc: view names, models, redirects.
- e2e:
  - remove the three fixmes;
  - add anonymous redirected to login;
  - add a POST without a CSRF token failing 403 for login, logout, allow, block and lexicon create;
  - add an editor denied on the queue.

**Risks**
- Spring Security on the classpath changes every response. Security headers are added to the API as well; that is intended. Boot's default user must not appear; our `UserDetailsService` bean prevents it.
- Keeping the coverage gate: the new JDBC code is again reachable only through e2e.
- The spec's `getByText("Lexicon version")` must match exactly one element.

### As built (after the architect and both reviews)

Where the code differs from the plan above:
- **Two filter chains, not three.** The API chain; then one chain for everything else, whose route table is `ConsoleAccess`, so unknown paths are denied and anonymous users are sent to login. Error dispatches are permitted by dispatcher type, not by an `/error` rule. `/vendor/htmx/**` and `/admin/assets/**` are open.
- **Lexicon add:**
  - `approved_by` is left empty, and the summary says "activated without second approval (skeleton)".
  - Id numbers are the highest in the whole table plus one.
  - Languages must have the id's shape (`LanguageTag.isPrintable`).
  - NONE severity and invisible formatting characters are rejected.
  - One-step add-and-activate is refused unless `screenwise.console.lexicon.activate-immediately` is set; only `e2e` sets it. `security.md` records the exception.
- **Queue:** resolve claims the item first (`update ... where status = 'OPEN' returning`) and rolls the claim back if the decision is not stored yet (409). The audit row carries ids and the verdict only.
- **Passwords** must be bcrypt, argon2, pbkdf2 or scrypt; `{noop}` is accepted only in `e2e`.
- **Browser hardening:**
  - strict CSP on the console;
  - htmx configured without eval, script tags or history cache;
  - SameSite=Lax on the session cookie.
- **Names as built:**
  - `ReviewQueueStore` and `JdbcReviewQueueStore`, `LexiconEditStore` and `JdbcLexiconEditStore`;
  - view models `QueueRow`, `LexiconEditor.Form` and `LexiconEditor.Entry`;
  - templates `fragments`, `login`, `home`, `queue` (with the `items` fragment), `lexicon` and `lexicon-new`;
  - own assets under `static/admin/assets/`.

## Follow-ups

1. **Proposed task: console OIDC login and role mapping.** `docs/standards/security.md` asks for OIDC console login with roles. This task builds form login with configured users, and no task replaces it: T-036 covers only the API. That is why there is no `SKELETON` marker on the users; the standard is not met until that task exists.
2. **Proposed, with the OIDC task:** an htmx-aware `AuthenticationEntryPoint` (answer `HX-Request` with 401 and `HX-Redirect: /admin/login`). Without it, a session that expires during the 5-second queue refresh swaps the login page into the table. After login the saved request does not matter: sign-in always lands on `/admin`.
3. **Human inbox:** operator-scoped console, and who allocates lexicon ids. T-031's importer must not run against a console-written database until the id question is answered.
4. **T-031:** DRAFT, review and two-person activation as separate steps (the `SKELETON` marker on `LexiconEditor`). The version row already says "activated without second approval (skeleton)", and `approved_by` stays empty.
5. **T-035:** the decision's current state shows the human outcome, and appeals join the queue (the `SKELETON` marker on `ReviewQueueService`).
6. **Before `/admin` is exposed beyond prof-dev (with the OIDC task):**
   - per-IP and per-username login throttling;
   - an absolute session lifetime, because the 5-second queue refresh keeps an idle session alive forever and design 11 asks for capped sessions (security review).
7. **T-030:** a retention rule for `exemplar.normalised_text`. It fills from Phase 1 now, for ALLOW verdicts too, and the owner's retention answer covered only `decision`.
8. **T-039:** `server.servlet.session.cookie.secure: true` and `server.forward-headers-strategy` behind a TLS-terminating proxy. Without them the console cookie lacks `Secure` and there is no HSTS.
9. **T-030:** append-only enforcement on `audit_log` in the database (already in its scope), and an index on `review_queue_item (status, created_at)` once the queue grows.
10. **Console polish (with the OIDC task or T-035):**
    - The 5-second refresh re-blurs severe text a reviewer has just revealed.
    - A 404 or 409 from Allow or Block arrives as problem JSON, which htmx ignores. The row stays with no message until the next refresh. It needs an `htmx:responseError` handler.

