# How the plan works

The plan is files in this folder. Agents and humans both read and write them; nothing important lives only in a chat session.

| File | Purpose | Who writes |
| --- | --- | --- |
| `ROADMAP.md` | Phases, their goals and exit criteria | Humans; agents propose changes by PR |
| `ORDER.md` | Recommended order of the current phase's tasks, in waves, with the human inputs each needs | Agents, with every change to tasks; reviewed by a human |
| `tasks/T-xxx-*.md` | One agent task each: one branch, one PR | `architect` via `/plan-phase`, approved by a human |
| `tasks/H-xxx-*.md` | Human-owned inputs and decisions | Humans |
| `PROGRESS.md` | Session log, newest first | Agents, every task |
| `HUMAN-INBOX.md` | Questions and decisions waiting for a human | Agents ask, humans answer |
| `gates/` | Phase gate reports | `/phase-gate`, signed off by a human merge |

## Task states

```
todo -> in_progress -> done        (normal path; 'done' reaches main when the PR merges)
             |
             +-> blocked           (question in HUMAN-INBOX.md, draft PR open)
review                              (optional: PR open and waiting on a human)
```

A task is **ready** when it is `todo`, owned by `agent`, all `depends_on` are `done` on `main`, and no `task/<ID>-*` branch exists. `python3 scripts/tasks.py next` applies exactly that rule, which is what lets the autonomous loop run without a database or a tracker. Among ready tasks it picks the first in `ORDER.md`'s recommended order; `python3 scripts/tasks.py order` shows the whole order with each task's state.

## Id ranges

| Range | Use |
| --- | --- |
| T-001 to T-009 | Phase 0, foundations |
| T-010 to T-019 | Phase 1, walking skeleton (ADR 0008) |
| T-020 to T-049 | Phase 1, thickening |
| T-050 to T-079 | Phase 2, deep review and admin console |
| T-080 to T-099 | Phase 3, learning |
| T-100 onward | Phase 4, depth |
| H-001 onward | Human-owned tasks |

Phases 2 to 4 are deliberately not broken into tasks yet. Run `/plan-phase <n>` when the previous phase's gate passes, so the plan reflects the code that exists.
