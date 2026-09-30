#!/usr/bin/env bash
# Imports the nchlt benign vocabulary from its pinned input (T-044). Usage: scripts/vocab/import-nchlt.sh [--refresh]
exec "$(dirname "$0")/run.sh" nchlt "$@"
