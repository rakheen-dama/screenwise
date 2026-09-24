#!/usr/bin/env python3
"""Task tool for the Screenwise build. State lives in docs/plan/tasks/*.md front matter.

Commands:
  status              summary by phase and status, plus what is ready next
  next [--all]        first ready agent task as 'ID MODEL' (exit 3 when none); --all lists every ready task
  show ID             print the task file
  set ID STATUS       change status: todo | in_progress | review | done | blocked
  validate            check ids, fields, dependencies and cycles (exit 1 on error)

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
    for tid in sorted(tasks):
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
