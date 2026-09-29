#!/usr/bin/env bash
# Latency gate (T-038): engine benchmarks and the API under the capacity profile, held to perf/thresholds.json.
# On demand and at phase gates, never in verify.sh (docs/standards/testing-strategy.md).
# Usage: ./scripts/perf.sh [engine|api|all]    (default all)
#   engine  JMH benchmarks over the reference data, about 4 minutes; results in screenwise-core/target/perf/
#   api     builds and starts prof-test, runs e2e/load/load.mjs (about 4 minutes of load), tears down;
#           results in e2e/output/perf/. Always its own prof-test: an E2E_BASE_URL in the environment is ignored,
#           so a leftover one cannot aim the load elsewhere (node e2e/load/load.mjs --base ... does that on purpose).
# PERF_MACHINE labels the results with what they were measured on; on GitHub Actions it defaults to the runner.
set -euo pipefail
cd "$(dirname "$0")/.."

if [[ -x ./mvnw ]]; then MVN=./mvnw; else MVN=mvn; fi
WHAT="${1:-all}"

engine() {
  # Clean, so JMH's processor sees every benchmark; the perf profile runs PerfGate once the tests compile, and no test.
  "$MVN" -B -Pperf -pl screenwise-core clean process-test-classes
}

api() {
  unset E2E_BASE_URL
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
