#!/usr/bin/env bash
# Imports the leipzig benign vocabulary from its pinned input (T-044). Usage: scripts/vocab/import-leipzig.sh [--refresh]
exec "$(dirname "$0")/run.sh" leipzig "$@"
