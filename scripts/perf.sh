#!/usr/bin/env bash
# Latency gate (T-038): engine benchmarks and the API under the capacity profile, held to perf/thresholds.json.
# On demand and at phase gates, never in verify.sh (docs/standards/testing-strategy.md).
# Usage: ./scripts/perf.sh [engine|api|all]    (default all)
#   engine  JMH benchmarks over the reference data, about 5 minutes; results in screenwise-core/target/perf/
#   api     builds and starts prof-test, runs e2e/load/load.mjs (about 4 minutes of load), tears down;
#           results in e2e/output/perf/. E2E_BASE_URL=... tests a running system instead.
# PERF_MACHINE labels the results with what they were measured on (for example "GitHub ubuntu-latest").
set -euo pipefail
cd "$(dirname "$0")/.."

if [[ -x ./mvnw ]]; then MVN=./mvnw; else MVN=mvn; fi
WHAT="${1:-all}"

engine() {
  # Clean, so JMH's processor sees every benchmark; the perf profile runs PerfGate once the tests compile, and no test.
  "$MVN" -B -Pperf -pl screenwise-core clean process-test-classes
}

api() {
  source scripts/lib/prof-test.sh
  trap prof_test_down EXIT
  prof_test_up perf
  node e2e/load/load.mjs --out e2e/output/perf/api.json
}

case "$WHAT" in
  engine) engine ;;
  api) api ;;
  all) engine; api ;;
  *) echo "usage: $0 [engine|api|all]" >&2; exit 2 ;;
esac
