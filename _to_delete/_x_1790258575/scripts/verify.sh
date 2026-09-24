#!/usr/bin/env bash
# The one quality gate. A task is not done until this passes from a clean checkout.
# Usage: ./scripts/verify.sh [--fast]
#   --fast  core module unit tests only (inner loop). Never a substitute for the full gate.
set -euo pipefail
cd "$(dirname "$0")/.."

if [[ -x ./mvnw ]]; then MVN=./mvnw; else MVN=mvn; fi

python3 scripts/tasks.py validate

if [[ "${1:-}" == "--fast" ]]; then
  exec "$MVN" -B -q -pl screenwise-core test
fi

# Full gate: compile, unit + integration tests, coverage thresholds, and every
# check that later tasks bind to the verify phase (format, static analysis, ArchUnit).
"$MVN" -B clean verify

echo "verify: OK"
