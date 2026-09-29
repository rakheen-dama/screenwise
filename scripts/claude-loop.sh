#!/usr/bin/env bash
# Autonomous build loop: one fresh Claude Code session per task, strictly one task at a time.
# State lives in the repo (task files, PROGRESS.md, HUMAN-INBOX.md), never in a session.
#
# Serial by construction: a task's PR is merged before the next task starts, so every task branches
# from a main that holds all the work before it. The script, not the model, decides the merge:
#   - CI on the PR is green (waited for here),
#   - the PR carries the label 'agent-approved', which /next-task adds only after the final
#     code-reviewer (and security-reviewer, where needed) verdict is APPROVE,
#   - the task is not human_gate: true, and the PR is not a draft.
# If a PR cannot land (red CI after one repair session, no approval, a human gate), the loop stops
# rather than stacking the next task on stale code. Draft '[BLOCKED]' PRs are parked work and do not
# stop the loop: nothing ready depends on them.
#
# Usage:   ./scripts/claude-loop.sh
# Stop:    touch .claude-stop        (the loop exits before starting the next task and removes the file,
#                                     so a stale one never blocks the next run)
#
# Output:
#   logs/<timestamp>-<ID>.json   full transcript of the session
#   logs/SUMMARY.md              the agent's own closing summary for every task, newest last: read this
#
# Environment:
#   MAX_TASKS        tasks to attempt this run                 (default 5)
#   MAX_TURNS        turn cap per task session                 (default 250)
#   PERMISSION_MODE  acceptEdits | auto                        (default acceptEdits)
#   AUTONOMY         2 = the loop merges each PR that is green and approved, then continues  (default)
#                    1 = leave each PR for a human; the loop stops after one task, since the
#                        next would be built without it
#   MODEL_OVERRIDE   force one model for every task            (default: the task's own 'model')
#   CI_TIMEOUT_MIN   minutes to wait for a PR's checks         (default 45)
set -uo pipefail
cd "$(dirname "$0")/.." || exit 1

MAX_TASKS="${MAX_TASKS:-5}"
MAX_TURNS="${MAX_TURNS:-250}"
PERMISSION_MODE="${PERMISSION_MODE:-acceptEdits}"
AUTONOMY="${AUTONOMY:-2}"
CI_TIMEOUT_MIN="${CI_TIMEOUT_MIN:-45}"
APPROVED_LABEL="agent-approved"
mkdir -p logs

command -v claude >/dev/null || { echo "claude CLI not found on PATH"; exit 1; }
command -v gh >/dev/null || { echo "gh CLI not found on PATH"; exit 1; }
[[ -z "$(git status --porcelain)" ]] || { echo "working tree not clean; commit or stash first"; exit 1; }
gh label create "$APPROVED_LABEL" --color 0e8a16 \
  --description "Final agent review verdict is APPROVE; the loop may merge on green CI" >/dev/null 2>&1 || true

update_main() {
  git switch -q main && git pull -q --ff-only && git fetch -q --prune
}

# Open, non-draft PRs from task branches, as "number branch" lines, oldest first.
open_task_prs() {
  gh pr list --state open --limit 50 --json number,headRefName,isDraft \
    --jq '[.[] | select((.headRefName | startswith("task/")) and (.isDraft | not))] | sort_by(.number) | .[] | "\(.number) \(.headRefName)"'
}

# Waits for every check on PR $1 to finish. Exit 0 when all passed (or were skipped).
wait_for_ci() {
  local pr="$1" deadline=$((SECONDS + CI_TIMEOUT_MIN * 60)) buckets
  while :; do
    # Empty until the checks register, a few seconds after a push.
    buckets=" $(gh pr checks "$pr" --json bucket --jq '[.[].bucket] | join(" ")' 2>/dev/null) "
    if [[ "$buckets" != "  " ]]; then
      [[ "$buckets" == *" fail "* || "$buckets" == *" cancel "* ]] && return 1
      [[ "$buckets" != *" pending "* ]] && return 0
    fi
    ((SECONDS > deadline)) && { echo "  CI on #$pr not finished after ${CI_TIMEOUT_MIN} min"; return 1; }
    sleep 30
  done
}

# Runs one /next-task session for task $1 (a new task, or a resume of its existing branch).
run_session() {
  local id="$1" model="$2" log
  log="logs/$(date +%Y%m%d-%H%M%S)-${id}.json"
  echo "  session: $id on $model (autonomy $AUTONOMY) -> $log"
  claude -p "/next-task $id autonomy=$AUTONOMY" \
    --model "$model" \
    --permission-mode "$PERMISSION_MODE" \
    --max-turns "$MAX_TURNS" \
    --output-format json >"$log" 2>&1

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
}

# Merges PR $1 (branch $2) if it may land; one repair session when CI is red. Exit 0 when merged.
land() {
  local pr="$1" branch="$2" id model state
  id="$(sed -E 's#^task/([TH]-[0-9]{3}).*#\1#' <<<"$branch")"
  echo "  landing #$pr ($branch)"

  if ((AUTONOMY < 2)); then
    echo "  AUTONOMY=$AUTONOMY: #$pr waits for a human merge"
    return 1
  fi
  if git show "origin/$branch:$(git ls-tree --name-only "origin/$branch" docs/plan/tasks/ | grep "/${id}-")" 2>/dev/null \
     | grep -q '^human_gate: true'; then
    echo "  $id is human_gate: true; a human merges #$pr"
    return 1
  fi

  if ! wait_for_ci "$pr"; then
    echo "  CI is not green on #$pr; one repair session"
    model="${MODEL_OVERRIDE:-$(python3 scripts/tasks.py show "$id" | sed -n 's/^model: //p')}"
    run_session "$id" "${model:-opus}"
    update_main
    state="$(gh pr view "$pr" --json state --jq .state)"
    [[ "$state" == "MERGED" ]] && return 0
    wait_for_ci "$pr" || { echo "  CI still red on #$pr; stopping for a human"; return 1; }
  fi

  state="$(gh pr view "$pr" --json state --jq .state)"
  [[ "$state" == "MERGED" ]] && return 0
  if ! gh pr view "$pr" --json labels --jq '.labels[].name' | grep -qx "$APPROVED_LABEL"; then
    echo "  #$pr has no '$APPROVED_LABEL' label (review not clean); stopping for a human"
    return 1
  fi
  # A human may have merged something meanwhile: bring the branch up to date and re-run CI first.
  if [[ "$(gh pr view "$pr" --json mergeStateStatus --jq .mergeStateStatus)" == "BEHIND" ]]; then
    gh pr update-branch "$pr" >/dev/null && sleep 10 && wait_for_ci "$pr" || { echo "  #$pr not green after updating"; return 1; }
  fi
  gh pr merge "$pr" --squash --delete-branch >/dev/null || { echo "  merge of #$pr failed"; return 1; }
  echo "  merged #$pr"
}

# Lands every open task PR, oldest first. Exit 1 if one cannot land.
land_open_prs() {
  local line
  while read -r line; do
    [[ -z "$line" ]] && continue
    land ${line} || return 1
    update_main
  done <<<"$(open_task_prs)"
}

update_main || { echo "cannot update main"; exit 1; }
# Work left open by an earlier run lands first; nothing new starts on top of it.
land_open_prs || { echo "an open task PR cannot land; merge or close it, then re-run"; exit 1; }

for ((i = 1; i <= MAX_TASKS; i++)); do
  [[ -f .claude-stop ]] && { rm -f .claude-stop; echo "stop file found (now removed); exiting"; break; }
  update_main || { echo "cannot update main"; exit 1; }

  next="$(python3 scripts/tasks.py next)" || {
    echo "no ready tasks. Run: python3 scripts/tasks.py status"
    break
  }
  id="${next%% *}"
  model="${MODEL_OVERRIDE:-${next##* }}"
  echo "[$i/$MAX_TASKS] $id"
  run_session "$id" "$model"
  update_main

  if python3 scripts/tasks.py show "$id" | grep -q '^status: done'; then
    echo "  $id is done on main"
    continue
  fi
  pr_line="$(open_task_prs | grep " task/${id}-" | head -1)"
  if [[ -n "$pr_line" ]]; then
    land ${pr_line} || { echo "stopping: #${pr_line%% *} did not land, and the next task would be built without it"; break; }
    update_main
    continue
  fi
  if gh pr list --state open --json headRefName,isDraft --jq '.[] | select(.isDraft) | .headRefName' | grep -q "^task/${id}-"; then
    echo "  $id parked as blocked (draft PR); see docs/plan/HUMAN-INBOX.md"
    continue
  fi
  echo "  $id made no visible progress; see logs/. Stopping so a human can look"
  break
done

git switch -q main 2>/dev/null || true
echo
echo "================ where things stand ================"
python3 scripts/tasks.py report
echo "Agent summaries: logs/SUMMARY.md"
