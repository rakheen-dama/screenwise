#!/usr/bin/env bash
# Autonomous build loop: one fresh Claude Code session per task, until nothing is ready.
# State lives in the repo (task files, PROGRESS.md, HUMAN-INBOX.md), never in a session.
#
# Usage:   ./scripts/claude-loop.sh
# Stop:    touch .claude-stop        (the loop exits before starting the next task)
#
# Output:
#   logs/<timestamp>-<ID>.json   full transcript of the session
#   logs/SUMMARY.md              the agent's own closing summary for every task, newest last: read this
#
# Environment:
#   MAX_TASKS        tasks to attempt this run                 (default 5)
#   MAX_TURNS        turn cap per task session                 (default 250)
#   PERMISSION_MODE  acceptEdits | auto                        (default acceptEdits)
#   AUTONOMY         1 = leave PRs for a human to merge        (default 1)
#                    2 = agent squash-merges after green CI and a clean review
#   MODEL_OVERRIDE   force one model for every task            (default: the task's own 'model')
set -uo pipefail
cd "$(dirname "$0")/.."

MAX_TASKS="${MAX_TASKS:-5}"
MAX_TURNS="${MAX_TURNS:-250}"
PERMISSION_MODE="${PERMISSION_MODE:-acceptEdits}"
AUTONOMY="${AUTONOMY:-1}"
mkdir -p logs

command -v claude >/dev/null || { echo "claude CLI not found on PATH"; exit 1; }
[[ -z "$(git status --porcelain)" ]] || { echo "working tree not clean; commit or stash first"; exit 1; }

failures=0
for ((i = 1; i <= MAX_TASKS; i++)); do
  [[ -f .claude-stop ]] && { echo "stop file found; exiting"; break; }

  git switch -q main && git pull -q --ff-only || { echo "cannot update main"; exit 1; }

  next="$(python3 scripts/tasks.py next)" || {
    echo "no ready tasks. Run: python3 scripts/tasks.py status"
    break
  }
  id="${next%% *}"
  model="${MODEL_OVERRIDE:-${next##* }}"
  log="logs/$(date +%Y%m%d-%H%M%S)-${id}.json"
  echo "[$i/$MAX_TASKS] $id on $model (autonomy $AUTONOMY) -> $log"

  claude -p "/next-task $id autonomy=$AUTONOMY" \
    --model "$model" \
    --permission-mode "$PERMISSION_MODE" \
    --max-turns "$MAX_TURNS" \
    --output-format json >"$log" 2>&1
  code=$?

  # Keep the agent's closing summary where a human will read it.
  python3 - "$log" "$id" "$model" >>logs/SUMMARY.md <<'PY' || true
import json, sys, datetime
raw = open(sys.argv[1], encoding="utf-8", errors="replace").read()
try:
    data = json.loads(raw)
except json.JSONDecodeError:
    data = []
items = data if isinstance(data, list) else [data]
results = [x for x in items if isinstance(x, dict) and x.get("type") == "result"]
last = results[-1] if results else {}
text = (last.get("result") or "").strip() or "(no closing summary; see the transcript)"
print(f"\n## {datetime.datetime.now():%Y-%m-%d %H:%M}  {sys.argv[2]} on {sys.argv[3]}  "
      f"({last.get('num_turns', '?')} turns, ${last.get('total_cost_usd', 0):.2f})\n")
print(text)
PY

  # Success means the task moved: it is done on main (merged), or a task branch exists
  # (PR open, or parked as blocked with a draft PR).
  git switch -q main 2>/dev/null && git pull -q --ff-only 2>/dev/null
  git fetch -q --prune 2>/dev/null
  if python3 scripts/tasks.py show "$id" | grep -q '^status: done' \
     || git branch -a --list "*task/${id}-*" | grep -q .; then
    failures=0
  else
    failures=$((failures + 1))
    echo "  task $id made no visible progress (claude exit $code); see $log"
    if ((failures >= 2)); then
      echo "two failures in a row; stopping so a human can look"
      break
    fi
  fi
done

git switch -q main 2>/dev/null || true
echo
echo "================ where things stand ================"
python3 scripts/tasks.py report
echo "Agent summaries: logs/SUMMARY.md"
