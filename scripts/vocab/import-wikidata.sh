#!/usr/bin/env bash
# Imports the wikidata benign vocabulary from its pinned input (T-044). Usage: scripts/vocab/import-wikidata.sh [--refresh]
exec "$(dirname "$0")/run.sh" wikidata "$@"
