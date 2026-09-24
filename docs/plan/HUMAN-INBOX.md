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

### [OPEN] T-006 needs `scripts/doctor.sh` edited, and agent sessions cannot get that approval (from T-006, 2026-09-24)
**Context:** `.claude/settings.json` puts `Edit(./scripts/**)` (and `gh pr merge`) on the "ask" list. The T-006 run was unattended, so both edit attempts on `scripts/doctor.sh` were refused. I did not work around it with shell redirection. Everything else in T-006 is done on branch `task/T-006-doctor-and-extensions`: the `db-extensions` readiness indicator with unit tests, the datasource, the runbook and the smoke-spec assertion. `verify.sh` is green, and security review said APPROVE. Separately, this machine has **Node 20**, so the doctor fails its `node 22+` check even on `main`. AC 1 ("passes and exits 0") cannot be shown here until Node is upgraded; that is an install, which is yours to do.
**Options:** A) Approve the doctor edit in an interactive session. The intended script is in the draft PR description. Then re-run `/next-task T-006`. B) Move `scripts/doctor.sh` from "ask" to "allow" (or allow it just for task branches), and keep the "ask" guard for `scripts/verify.sh`, `scripts/e2e.sh` and CI. C) Merge the finished part as is and split the doctor work into its own task.
**Recommendation:** A for this task, and think about B: `doctor.sh` only reports, while `verify.sh`, `e2e.sh` and `.github/` are the gates worth guarding. Also upgrade Node to 22 LTS on this machine.
**Blocks:** T-006, and through it T-011 (which depends on T-006).
**Answer:**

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
