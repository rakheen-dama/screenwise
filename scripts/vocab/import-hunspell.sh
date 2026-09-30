#!/usr/bin/env bash
# Imports the hunspell benign vocabulary from its pinned input (T-044). Usage: scripts/vocab/import-hunspell.sh [--refresh]
exec "$(dirname "$0")/run.sh" hunspell "$@"
