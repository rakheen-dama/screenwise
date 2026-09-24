#!/usr/bin/env bash
# SessionStart hook: whatever this prints is added to the session's context.
cd "${CLAUDE_PROJECT_DIR:-.}" || exit 0
echo "## Build state at session start"
echo "Branch: $(git branch --show-current 2>/dev/null || echo 'n/a')"
python3 scripts/tasks.py status 2>/dev/null || echo "(tasks.py unavailable)"
if [[ -f docs/plan/HUMAN-INBOX.md ]]; then
  # count only real items, below the '---' line that ends the template
  open_items=$(awk '/^---$/{f=1} f && /^### \[OPEN\]/{n++} END{print n+0}' docs/plan/HUMAN-INBOX.md)
  echo "Open human-inbox items: ${open_items:-0}"
fi
exit 0
