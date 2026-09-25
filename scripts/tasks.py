#!/usr/bin/env python3
"""Task tool for the Screenwise build. State lives in docs/plan/tasks/*.md front matter.

Commands:
  status              summary by phase and status, plus what is ready next (in recommended order)
  order               every task in the recommended order of docs/plan/ORDER.md, with wave and state
  next [--all]        first ready agent task as 'ID MODEL' (exit 3 when none); --all lists every ready task.
                      Ready tasks come in the order docs/plan/ORDER.md recommends, then by id.
  show ID             print the task file
  set ID STATUS       change status: todo | in_progress | review | done | blocked
  validate            check ids, fields, dependencies, cycles, and that ORDER.md lists every open
                      agent task after its dependencies (exit 1 on error)
  report              plain-language state for a human: done, waiting for merge, blocked, what needs you

A task is READY when status is todo, owner is agent, every dependency is done,
and no git branch named task/<ID>-* exists locally or on origin (that means it is in flight).
Standard library only, so it runs anywhere python3 exists.
"""
from __future__ import annotations

import pathlib
import re
import subprocess
import sys

ROOT = pathlib.Path(__file__).resolve().parent.parent
TASK_DIR = ROOT / "docs" / "plan" / "tasks"
STATUSES = ("todo", "in_progress", "review", "done", "blocked")
OWNERS = ("agent", "human")
MODELS = ("opus", "fable")
REQUIRED = ("id", "title", "phase", "status", "owner")
ID_RE = re.compile(r"^[TH]-\d{3}$")


def parse(path: pathlib.Path) -> dict:
    text = path.read_text(encoding="utf-8")
    if not text.startswith("---\n"):
        raise ValueError(f"{path.name}: missing front matter")
    end = text.find("\n---", 4)
    if end < 0:
        raise ValueError(f"{path.name}: unterminated front matter")
    meta: dict = {"_path": path}
    for line in text[4:end].splitlines():
        if not line.strip() or line.lstrip().startswith("#"):
            continue
        key, sep, value = line.partition(":")
        if not sep:
            raise ValueError(f"{path.name}: bad front matter line: {line!r}")
        value = value.strip()
        if value.startswith("[") and value.endswith("]"):
            meta[key.strip()] = [v.strip().strip("'\"") for v in value[1:-1].split(",") if v.strip()]
        else:
            meta[key.strip()] = value.strip("'\"")
    return meta


def load() -> dict[str, dict]:
    tasks: dict[str, dict] = {}
    for path in sorted(TASK_DIR.glob("*.md")):
        if path.name.startswith("_") or path.name == "README.md":
            continue
        meta = parse(path)
        tid = meta.get("id", "")
        if tid in tasks:
            raise ValueError(f"duplicate id {tid}: {path.name} and {tasks[tid]['_path'].name}")
        tasks[tid] = meta
    return tasks


def validate(tasks: dict[str, dict]) -> list[str]:
    errors: list[str] = []
    for tid, t in tasks.items():
        name = t["_path"].name
        for field in REQUIRED:
            if not t.get(field):
                errors.append(f"{name}: missing '{field}'")
        if not ID_RE.match(tid):
            errors.append(f"{name}: id '{tid}' must look like T-001 or H-001")
        elif not name.startswith(tid):
            errors.append(f"{name}: file name must start with its id {tid}")
        if t.get("status") not in STATUSES:
            errors.append(f"{name}: status '{t.get('status')}' not in {STATUSES}")
        if t.get("owner") not in OWNERS:
            errors.append(f"{name}: owner '{t.get('owner')}' not in {OWNERS}")
        if t.get("owner") == "agent" and t.get("model") not in MODELS:
            errors.append(f"{name}: agent task needs model in {MODELS}")
        for dep in t.get("depends_on", []) or []:
            if dep not in tasks:
                errors.append(f"{name}: unknown dependency {dep}")

    # cycle detection
    state: dict[str, int] = {}

    def visit(tid: str, trail: list[str]) -> None:
        if state.get(tid) == 2:
            return
        if state.get(tid) == 1:
            errors.append("dependency cycle: " + " -> ".join(trail + [tid]))
            return
        state[tid] = 1
        for dep in tasks[tid].get("depends_on", []) or []:
            if dep in tasks:
                visit(dep, trail + [tid])
        state[tid] = 2

    for tid in tasks:
        visit(tid, [])
    return errors + validate_order(tasks)


ORDER_FILE = ROOT / "docs" / "plan" / "ORDER.md"


def recommended_order() -> list[tuple[str, str]]:
    """(task id, wave label) in the order docs/plan/ORDER.md lists them; the first bold mention counts."""
    if not ORDER_FILE.exists():
        return []
    order: list[tuple[str, str]] = []
    seen: set[str] = set()
    wave = ""
    for line in ORDER_FILE.read_text(encoding="utf-8").splitlines():
        heading = re.match(r"^#{2,3} (Wave \d+)", line)
        if heading:
            wave = heading.group(1)
            continue
        if line.startswith("## ") and not heading:
            wave = ""
        if not line.lstrip().startswith("|") or not wave:
            continue
        # One task per table row: the first bold id; later ones are dependencies in the "After" column.
        first = re.search(r"\*\*(T-\d{3})\*\*", line)
        if first and first.group(1) not in seen:
            seen.add(first.group(1))
            order.append((first.group(1), wave))
    return order


def order_key(tasks: dict[str, dict]):
    """Sort key: position in ORDER.md first, then id for anything it does not list."""
    position = {tid: i for i, (tid, _) in enumerate(recommended_order())}
    return lambda tid: (position.get(tid, len(position)), tid)


def validate_order(tasks: dict[str, dict]) -> list[str]:
    """ORDER.md must list every open agent task, only real tasks, and never a task before its dependencies."""
    if not ORDER_FILE.exists():
        return []
    errors: list[str] = []
    listed = [tid for tid, _ in recommended_order()]
    position = {tid: i for i, tid in enumerate(listed)}
    for tid in listed:
        if tid not in tasks:
            errors.append(f"ORDER.md: lists unknown task {tid}")
    for tid, t in tasks.items():
        if t.get("owner") == "agent" and t.get("status") != "done" and tid not in position:
            errors.append(f"ORDER.md: open task {tid} is not listed")
    for tid in listed:
        for dep in tasks.get(tid, {}).get("depends_on", []) or []:
            if dep in position and position[dep] > position[tid]:
                errors.append(f"ORDER.md: {tid} is listed before its dependency {dep}")
    return errors


def in_flight_ids() -> set[str]:
    try:
        out = subprocess.run(
            ["git", "branch", "-a", "--list", "*task/*", "--format=%(refname:short)"],
            cwd=ROOT, capture_output=True, text=True, timeout=15, check=False,
        ).stdout
    except (OSError, subprocess.SubprocessError):
        return set()
    return set(re.findall(r"task/([TH]-\d{3})", out))


def ready(tasks: dict[str, dict]) -> list[dict]:
    flying = in_flight_ids()
    result = []
    for tid in sorted(tasks, key=order_key(tasks)):
        t = tasks[tid]
        if t.get("status") != "todo" or t.get("owner") != "agent" or tid in flying:
            continue
        deps = t.get("depends_on", []) or []
        if all(tasks.get(d, {}).get("status") == "done" for d in deps):
            result.append(t)
    return result


def cmd_status(tasks: dict[str, dict]) -> int:
    phases: dict[str, dict[str, int]] = {}
    for t in tasks.values():
        phases.setdefault(t.get("phase", "?"), {}).setdefault(t.get("status", "?"), 0)
        phases[t.get("phase", "?")][t.get("status", "?")] += 1
    print("Phase  " + "  ".join(f"{s:>11}" for s in STATUSES))
    for phase in sorted(phases):
        print(f"{phase:>5}  " + "  ".join(f"{phases[phase].get(s, 0):>11}" for s in STATUSES))
    for label, wanted in (("In progress", "in_progress"), ("In review", "review"), ("Blocked", "blocked")):
        rows = [t for t in tasks.values() if t.get("status") == wanted]
        if rows:
            print(f"\n{label}:")
            for t in sorted(rows, key=lambda r: r["id"]):
                print(f"  {t['id']}  {t['title']}")
    humans = [t for t in tasks.values() if t.get("owner") == "human" and t.get("status") != "done"]
    if humans:
        print("\nWaiting on humans:")
        for t in sorted(humans, key=lambda r: r["id"]):
            print(f"  {t['id']}  [{t['status']}]  {t['title']}")
    rdy = ready(tasks)
    print("\nReady for agents:" if rdy else "\nReady for agents: none")
    for t in rdy:
        print(f"  {t['id']}  ({t.get('model')})  {t['title']}")
    if recommended_order():
        print("\nThe full recommended order: python3 scripts/tasks.py order  (docs/plan/ORDER.md)")
    return 0


def cmd_order(tasks: dict[str, dict]) -> int:
    order = recommended_order()
    if not order:
        print("No docs/plan/ORDER.md; tasks run in dependency order, lowest id first.")
        return 0
    flying = in_flight_ids()
    ready_ids = {t["id"] for t in ready(tasks)}
    print("Recommended order (docs/plan/ORDER.md). Work down the list; NEXT is the one to do now.\n")
    last_wave = None
    next_id = next((tid for tid, _ in order if tid in ready_ids), None)
    for n, (tid, wave) in enumerate(order, 1):
        t = tasks.get(tid, {})
        if wave != last_wave:
            print(wave)
            last_wave = wave
        status = t.get("status", "?")
        if status == "todo":
            if tid == next_id:
                state = "NEXT  (/next-task " + tid + ")"
            elif tid in ready_ids:
                state = "READY"
            elif tid in flying:
                state = "in flight"
            else:
                waiting = [d for d in t.get("depends_on", []) or [] if tasks.get(d, {}).get("status") != "done"]
                state = "waits for " + ", ".join(waiting) if waiting else "todo"
        else:
            state = status
        gate = "  [human gate]" if t.get("human_gate") == "true" else ""
        print(f"  {n:>2}. {tid}  {state:<26} ({t.get('model', '-')})  {t.get('title', '')}{gate}")
    return 0


def cmd_set(tasks: dict[str, dict], tid: str, status: str) -> int:
    if tid not in tasks:
        print(f"unknown task {tid}", file=sys.stderr)
        return 1
    if status not in STATUSES:
        print(f"status must be one of {STATUSES}", file=sys.stderr)
        return 1
    path = tasks[tid]["_path"]
    text = path.read_text(encoding="utf-8")
    new, n = re.subn(r"(?m)^status:.*$", f"status: {status}", text, count=1)
    if n != 1:
        print(f"{path.name}: no status line", file=sys.stderr)
        return 1
    path.write_text(new, encoding="utf-8")
    print(f"{tid} -> {status}")
    return 0


def branch_map() -> dict[str, list[str]]:
    """task id -> branch names that exist for it (local or origin)."""
    try:
        out = subprocess.run(
            ["git", "branch", "-a", "--list", "*task/*", "--format=%(refname:short)"],
            cwd=ROOT, capture_output=True, text=True, timeout=15, check=False,
        ).stdout
    except (OSError, subprocess.SubprocessError):
        return {}
    result: dict[str, list[str]] = {}
    for line in out.split():
        m = re.search(r"task/([TH]-\d{3})", line)
        if m:
            result.setdefault(m.group(1), []).append(line)
    return result


def branch_status(tid: str) -> str:
    """Status of the task file on its branch (may differ from the working tree on main)."""
    for ref in (f"origin/task/{tid}", f"task/{tid}"):
        try:
            out = subprocess.run(
                ["git", "for-each-ref", "--format=%(refname:short)", f"refs/remotes/{ref}-*", f"refs/heads/{ref}-*"],
                cwd=ROOT, capture_output=True, text=True, timeout=15, check=False,
            ).stdout.split()
        except (OSError, subprocess.SubprocessError):
            return "?"
        for branch in out:
            files = subprocess.run(["git", "ls-tree", "--name-only", branch, "docs/plan/tasks/"],
                                   cwd=ROOT, capture_output=True, text=True, timeout=15, check=False).stdout.split()
            for f in files:
                if f.split("/")[-1].startswith(tid):
                    text = subprocess.run(["git", "show", f"{branch}:{f}"], cwd=ROOT, capture_output=True,
                                          text=True, timeout=15, check=False).stdout
                    m = re.search(r"(?m)^status:\s*(\S+)", text)
                    return m.group(1) if m else "?"
    return "?"


def open_inbox() -> list[str]:
    path = ROOT / "docs" / "plan" / "HUMAN-INBOX.md"
    if not path.exists():
        return []
    seen_rule, items = False, []
    for line in path.read_text(encoding="utf-8").splitlines():
        if line.strip() == "---":
            seen_rule = True
        elif seen_rule and line.startswith("### [OPEN]"):
            items.append(line[len("### [OPEN] "):].strip())
    return items


def cmd_report(tasks: dict[str, dict]) -> int:
    branches = branch_map()
    done_main = [t for t in tasks.values() if t.get("status") == "done"]
    print(f"DONE ON MAIN ({len(done_main)}):")
    for t in sorted(done_main, key=lambda r: r["id"]):
        print(f"  {t['id']}  {t['title']}")

    waiting_merge, blocked, in_flight = [], [], []
    for tid, t in sorted(tasks.items()):
        if t.get("status") == "done" or tid not in branches:
            continue
        bs = branch_status(tid)
        if bs == "done":
            waiting_merge.append(t)
        elif bs == "blocked" or t.get("status") == "blocked":
            blocked.append(t)
        else:
            in_flight.append((t, bs))
    print(f"\nFINISHED, WAITING FOR MERGE ({len(waiting_merge)}):  (a PR exists; nothing depending on it can start until merged)")
    for t in waiting_merge:
        print(f"  {t['id']}  {t['title']}")
    print(f"\nBLOCKED ({len(blocked)}):  (draft PR + a question in HUMAN-INBOX.md)")
    for t in blocked:
        print(f"  {t['id']}  {t['title']}")
    if in_flight:
        print(f"\nIN FLIGHT ({len(in_flight)}):")
        for t, bs in in_flight:
            print(f"  {t['id']}  [{bs}]  {t['title']}")

    inbox = open_inbox()
    print(f"\nOPEN QUESTIONS FOR YOU ({len(inbox)}):")
    for q in inbox:
        print(f"  - {q}")

    gates = [t for t in sorted(tasks.values(), key=lambda r: r["id"])
             if t.get("human_gate") == "true" and t.get("status") != "done"]
    if gates:
        print(f"\nNEXT MILESTONE NEEDING YOU:  {gates[0]['id']}  {gates[0]['title']}")

    rdy = ready(tasks)
    print(f"\nREADY FOR THE LOOP ({len(rdy)}):" + ("" if rdy else "  none"))
    for t in rdy:
        print(f"  {t['id']}  ({t.get('model')})  {t['title']}")

    todo = [t for t in tasks.values() if t.get("owner") == "agent" and t.get("status") != "done"]
    print(f"\nWHAT TO DO NOW:")
    if waiting_merge:
        print("  1. Merge the finished PRs above (squash). Then re-run the loop; dependents become ready.")
    if inbox or blocked:
        print("  2. Answer the open questions in docs/plan/HUMAN-INBOX.md (change [OPEN] to [ANSWERED]), then `/next-task <ID>` for each blocked task.")
    if not waiting_merge and not inbox and not blocked and not rdy and todo:
        print("  Nothing is ready and nothing is waiting for you: check `python3 scripts/tasks.py status` for human-owned tasks on the critical path.")
    if not todo:
        print("  All agent tasks are done. Run /phase-gate for the current phase.")
    return 0


def main(argv: list[str]) -> int:
    if len(argv) < 2:
        print(__doc__)
        return 2
    try:
        tasks = load()
    except ValueError as exc:
        print(f"error: {exc}", file=sys.stderr)
        return 1
    cmd = argv[1]
    if cmd == "validate":
        errors = validate(tasks)
        for e in errors:
            print(f"error: {e}", file=sys.stderr)
        if not errors:
            print(f"tasks: {len(tasks)} valid")
        return 1 if errors else 0
    if cmd == "status":
        return cmd_status(tasks)
    if cmd == "report":
        return cmd_report(tasks)
    if cmd == "order":
        return cmd_order(tasks)
    if cmd == "next":
        rdy = ready(tasks)
        if not rdy:
            return 3
        for t in rdy if "--all" in argv else rdy[:1]:
            print(f"{t['id']} {t.get('model')}")
        return 0
    if cmd == "show" and len(argv) == 3:
        if argv[2] not in tasks:
            print(f"unknown task {argv[2]}", file=sys.stderr)
            return 1
        print(tasks[argv[2]]["_path"].read_text(encoding="utf-8"))
        return 0
    if cmd == "set" and len(argv) == 4:
        return cmd_set(tasks, argv[2], argv[3])
    print(__doc__)
    return 2


if __name__ == "__main__":
    sys.exit(main(sys.argv))
