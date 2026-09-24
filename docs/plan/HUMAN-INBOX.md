# Human inbox

Agents put questions here when a decision belongs to a human. Humans answer in place, change `[OPEN]` to `[ANSWERED]`, and re-run the blocked task with `/next-task <ID>`.

Template:

```
### [OPEN] <short question> (from <task id>, <date>)
**Context:** what the agent was doing and what it found.
**Options:** A ..., B ...
**Recommendation:** what the agent would choose and why.
**Blocks:** task ids.
**Answer:** (human writes here)
```

---

### [OPEN] `main` has no branch protection, but H-001 is marked done (from T-001, 2026-09-24)
**Context:** while checking what T-001's PR had to satisfy before merging, `gh api repos/rakheen-dama/screenwise/branches/main/protection` returned `404 Branch not protected`. H-001's checklist includes "Branch protection on `main`: PRs only, CI check `build` required, no force-push", and H-001's status is `done`, but none of its checklist boxes are ticked. So right now anything can push or force-push straight to `main`, no PR is required, and no status check is required to merge — including the `build` job this task just turned green. Nothing in T-001 depends on this and it did not block the PR; it is a Phase 0 control that is simply not on.
**Options:** A) turn on the protection H-001 describes — PRs only, `build` required, no force-push — and leave H-001 done. B) reopen H-001 until its checklist is actually ticked. C) decide protection is not wanted on a private solo repository and edit H-001 to say so, since the root `CLAUDE.md` rule "never push to `main`, force-push, or merge a PR unless the task run says `autonomy=2`" is then the only thing enforcing it, and that is a convention agents follow rather than a control the platform enforces.
**Recommendation:** A. It costs one settings change, it is what makes `autonomy=2` safe rather than merely conventional, and the required check now exists and passes in 48s. Do **not** make `e2e` required yet — it cannot pass until T-014.
**Blocks:** nothing. Raised for visibility.
**Answer:**

### [OPEN] Design open questions from section 17 (from H-006, 2026-09-19)
**Context:** the design document lists nine open questions. Several change engineering choices in Phases 1 and 2.
**Options:** answer each in `docs/design/15-delivery-risks.md` under "Open questions".
**Recommendation:** answer these four before Phase 1 ends: existing corpus or cold start; may text leave South Africa for deep review; single platform or multi-tenant product; expected request volume.
**Blocks:** H-006; informs T-036, T-039 and Phase 2 planning.
**Answer:**
