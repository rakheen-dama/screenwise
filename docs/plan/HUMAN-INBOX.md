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

### [OPEN] Design open questions from section 17 (from H-006, 2026-09-19)
**Context:** the design document lists nine open questions. Several change engineering choices in Phases 1 and 2.
**Options:** answer each in `docs/design/15-delivery-risks.md` under "Open questions".
**Recommendation:** answer these four before Phase 1 ends: existing corpus or cold start; may text leave South Africa for deep review; single platform or multi-tenant product; expected request volume.
**Blocks:** H-006; informs T-036, T-039 and Phase 2 planning.
**Answer:**
