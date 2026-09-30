#!/usr/bin/env bash
# Autonomous build loop: one fresh Claude Code session per task, strictly one task at a time.
# State lives in the repo (task files, PROGRESS.md, HUMAN-INBOX.md), never in a session.
#
# Serial by construction: a task's PR is merged before the next task starts, so every task branches
# from a main that holds all the work before it. The script, not the model, decides the merge:
#   - CI on the PR is green (waited for here),
#   - the PR carries the label 'agent-approved', which /next-task adds only after the final
#     code-reviewer (and security-reviewer, where needed) verdict is APPROVE,
#   - every review comment on the current code (CodeRabbit's or a human's) has a reply on its
#     thread: "fixed in <sha>", or why not,
#   - the task is not human_gate: true, and the PR is not a draft.
# A headless session ends whenever the model ends its turn, for example to "wait" for a background
# command. If a session exits with its task unfinished (uncommitted changes, or no PR yet), the loop
# resumes that same session (claude -p --resume) up to MAX_RESUMES times before it gives up.
# Red CI or unanswered review comments get one repair session on the same branch.
# If a PR cannot land (still red or unanswered after that, no approval, a human gate), the loop stops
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
#   MAX_RESUMES      resumes of a session that ended with its task unfinished  (default 3)
set -uo pipefail
cd "$(dirname "$0")/.." || exit 1

MAX_TASKS="${MAX_TASKS:-5}"
MAX_TURNS="${MAX_TURNS:-250}"
PERMISSION_MODE="${PERMISSION_MODE:-acceptEdits}"
AUTONOMY="${AUTONOMY:-2}"
CI_TIMEOUT_MIN="${CI_TIMEOUT_MIN:-45}"
MAX_RESUMES="${MAX_RESUMES:-3}"
CONTINUE_PROMPT="Your last turn ended with the task unfinished, and in this headless run ending a turn ends the session. \
Carry on with the task from where you are: nothing you started in the background is still running. \
Run every command in the foreground (benchmarks, verify.sh, e2e.sh, gh pr checks --watch) with a timeout long enough to finish, \
never wait for a notification, and wait for subagents to return. Finish with the PR open, or the task parked as blocked."
APPROVED_LABEL="agent-approved"
mkdir -p logs

command -v claude >/dev/null || { echo "claude CLI not found on PATH"; exit 1; }
command -v gh >/dev/null || { echo "gh CLI not found on PATH"; exit 1; }
branch_now="$(git branch --show-current)"
if [[ -n "$(git status --porcelain)" && "$branch_now" != task/* ]]; then
  echo "working tree not clean; commit or stash first"
  exit 1
fi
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

# Runs one /next-task session for task $1 on model $2, or resumes session $3 when given.
# Leaves the session id in LAST_SESSION.
LAST_SESSION=""
run_session() {
  local id="$1" model="$2" resume="${3:-}" log
  log="logs/$(date +%Y%m%d-%H%M%S)-${id}.json"
  if [[ -n "$resume" ]]; then
    echo "  resuming $id session $resume -> $log"
    claude -p "$CONTINUE_PROMPT" --resume "$resume" \
      --model "$model" \
      --permission-mode "$PERMISSION_MODE" \
      --max-turns "$MAX_TURNS" \
      --output-format json >"$log" 2>&1
  else
    echo "  session: $id on $model (autonomy $AUTONOMY) -> $log"
    claude -p "/next-task $id autonomy=$AUTONOMY" \
      --model "$model" \
      --permission-mode "$PERMISSION_MODE" \
      --max-turns "$MAX_TURNS" \
      --output-format json >"$log" 2>&1
  fi
  LAST_SESSION="$(session_of "$log")"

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

# How many review comments on PR $1 sit on the current code with no reply on their thread.
# Outdated comments (their line is gone) were acted on by a later commit and do not count.
unanswered_comments() {
  gh api "repos/{owner}/{repo}/pulls/$1/comments?per_page=100" --jq '
    [.[] | select(.in_reply_to_id != null) | .in_reply_to_id] as $answered
    | [.[] | select(.in_reply_to_id == null and .line != null)
           | select(.id as $id | ($answered | index($id)) | not)]
    | length' 2>/dev/null || echo "unknown"
}

# The session id recorded in transcript $1, or nothing.
session_of() {
  python3 - "$1" <<'PY' 2>/dev/null || true
import json, sys
try:
    data = json.load(open(sys.argv[1], encoding="utf-8", errors="replace"))
except (OSError, json.JSONDecodeError):
    sys.exit(0)
items = data if isinstance(data, list) else [data]
ids = [x.get("session_id") for x in items if isinstance(x, dict) and x.get("session_id")]
print(ids[-1] if ids else "")
PY
}

# True when the checkout is on task $1's branch and the session stopped short of handing it over:
# uncommitted changes, or no PR for the branch yet.
unfinished() {
  local id="$1" branch
  branch="$(git branch --show-current)"
  [[ "$branch" == "task/${id}-"* ]] || return 1
  [[ -n "$(git status --porcelain)" ]] && return 0
  [[ -z "$(gh pr list --state all --head "$branch" --json number --jq '.[].number' 2>/dev/null)" ]]
}

# Runs task $1 on model $2 (or resumes session $3), then resumes the session while the task is
# unfinished, up to MAX_RESUMES times. Exit 1 if it is still unfinished.
drive() {
  local id="$1" model="$2" resume="${3:-}" attempt
  run_session "$id" "$model" "$resume"
  for ((attempt = 1; attempt <= MAX_RESUMES; attempt++)); do
    unfinished "$id" || return 0
    [[ -n "$LAST_SESSION" ]] || { echo "  $id is unfinished and its session id is unknown"; return 1; }
    echo "  $id is unfinished (attempt $attempt of $MAX_RESUMES)"
    run_session "$id" "$model" "$LAST_SESSION"
  done
  ! unfinished "$id" || { echo "  $id is still unfinished after $MAX_RESUMES resumes"; return 1; }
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

  # CI includes CodeRabbit's check, so its comments are in once CI has finished.
  local ci open repaired=""
  while :; do
    if wait_for_ci "$pr"; then ci="green"; else ci="red"; fi
    state="$(gh pr view "$pr" --json state --jq .state)"
    [[ "$state" == "MERGED" ]] && return 0
    open="$(unanswered_comments "$pr")"
    [[ "$ci" == "green" && "$open" == "0" ]] && break
    if [[ -n "$repaired" ]]; then
      echo "  #$pr after a repair session: CI $ci, $open unanswered review comments; stopping for a human"
      return 1
    fi
    echo "  #$pr: CI $ci, $open unanswered review comments; one repair session"
    repaired=1
    model="${MODEL_OVERRIDE:-$(python3 scripts/tasks.py show "$id" | sed -n 's/^model: //p')}"
    drive "$id" "${model:-opus}" || return 1
    update_main
  done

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

# A session an earlier run left unfinished on its task branch is resumed first.
if [[ "$branch_now" =~ ^task/([TH]-[0-9]{3}) ]]; then
  id="${BASH_REMATCH[1]}"
  if unfinished "$id"; then
    last_log="$(ls -t logs/*-"${id}".json 2>/dev/null | head -1)"
    session="$( [[ -n "$last_log" ]] && session_of "$last_log")"
    [[ -n "$session" ]] || { echo "$branch_now is unfinished and no session to resume was found in logs/"; exit 1; }
    model="${MODEL_OVERRIDE:-$(python3 scripts/tasks.py show "$id" | sed -n 's/^model: //p')}"
    echo "resuming unfinished $id from $last_log"
    drive "$id" "${model:-opus}" "$session" || { echo "stopping: $id is unfinished; see logs/"; exit 1; }
  fi
fi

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
  drive "$id" "$model" || { echo "stopping: $id is unfinished on its branch; see logs/"; break; }
  update_main || { echo "cannot update main after $id"; break; }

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
