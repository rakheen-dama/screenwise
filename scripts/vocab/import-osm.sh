#!/usr/bin/env bash
# Imports the osm benign vocabulary from its pinned input (T-044). Usage: scripts/vocab/import-osm.sh [--refresh]
exec "$(dirname "$0")/run.sh" osm "$@"
