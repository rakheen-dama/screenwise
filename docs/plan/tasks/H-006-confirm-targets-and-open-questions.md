---
id: H-006
title: Confirm numeric targets and answer the design's open questions
phase: 0
status: todo
owner: human
depends_on: []
---

## Goal

Turn the proposals in `docs/design/01-scope-requirements.md` and the open questions in `docs/design/15-delivery-risks.md` into decisions.

## Checklist

- [x] Targets per severity tier: false-allow, false-block, single-call resolution, latency. Set by Claude at the owner's request (2026-09-25) and recorded as assumptions in `01-scope-requirements.md`, section 2.
- [ ] Existing corpus of group names, or cold start? Not yet; can be sourced (specification pending).
- [x] May text leave South Africa for deep review? Yes (2026-09-25).
- [x] Internal service or multi-tenant product? Single service (2026-09-25).
- [x] Expected request volume at launch and peak. Launch: about 1,000 a day (owner). Peak and capacity set as assumptions at the owner's request (2026-09-25): `01-scope-requirements.md`, section 2.
- [x] What clients do with REVIEW while waiting. Allow provisionally (2026-09-25).
- [ ] Answer the matching item in `docs/plan/HUMAN-INBOX.md`.
