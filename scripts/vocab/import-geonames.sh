#!/usr/bin/env bash
# Imports the geonames benign vocabulary from its pinned input (T-044). Usage: scripts/vocab/import-geonames.sh [--refresh]
exec "$(dirname "$0")/run.sh" geonames "$@"
