#!/usr/bin/env python3
"""PreToolUse guard for Bash. Blocks the shortcuts that quietly destroy quality or history.

Reads the hook payload on stdin. Exit 2 blocks the command and returns the message to Claude.
"""
import json
import re
import sys

RULES = [
    (r"-DskipTests|-Dmaven\.test\.skip|-Djacoco\.skip|-Djacoco\.check\.skip|-Dspotless\.(check|apply)\.skip|-Denforcer\.skip",
     "Skipping tests or quality checks is not allowed. Fix the failure, or mark the task blocked and explain why."),
    (r"\bgit\s+(commit|push)\b.*--no-verify", "--no-verify is not allowed."),
    (r"\bgit\s+push\b.*(--force\b|--force-with-lease\b|\s-f\b)", "Force-push is not allowed."),
    (r"\bgit\s+push\b[^|;&]*\s(HEAD:|[\w./-]+:)?main(\s|$)", "Never push to main. Push the task branch and open a PR."),
    (r"\bgit\s+reset\s+--hard\b", "git reset --hard is not allowed in agent sessions."),
    (r"\bgit\s+clean\b.*-[a-zA-Z]*f", "git clean -f is not allowed in agent sessions."),
    (r"\bgit\s+(checkout|restore)\s+(--\s+)?\.(\s|$)", "Discarding the whole working tree is not allowed."),
    (r"\bmvnw?\b.*\b(deploy|release:)", "Deploy and release goals are run by humans or CI only."),
    (r"\brm\s+-[a-zA-Z]*r[a-zA-Z]*\s+(/|~|\$HOME|\.\.?)(\s|$)", "Refusing a recursive delete of a root, home or parent path."),
    (r"\bgh\s+(repo\s+delete|secret\s|api\s.*-X\s*(DELETE|PUT))", "Repository administration is for humans."),
]


def main() -> int:
    try:
        payload = json.load(sys.stdin)
    except json.JSONDecodeError:
        return 0
    if payload.get("tool_name") != "Bash":
        return 0
    command = (payload.get("tool_input") or {}).get("command", "")
    for pattern, message in RULES:
        if re.search(pattern, command):
            print(f"Blocked by .claude/hooks/guard_bash.py: {message}", file=sys.stderr)
            return 2
    return 0


if __name__ == "__main__":
    sys.exit(main())
