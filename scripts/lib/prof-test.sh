# Starts and stops the prof-test stack for scripts/e2e.sh and scripts/perf.sh. Source it after `cd` to the repo root.
# Sets ROOT, OUT (e2e/output, where the app log lands) and E2E_BASE_URL; call prof_test_up, and install
# prof_test_down as the EXIT trap. KEEP_STACK=1 leaves the stack up for debugging.

ROOT="$PWD"
# Absolute paths: the cleanup trap may run after a cd.
COMPOSE=(docker compose -f "$ROOT/docker-compose.test.yml")
OUT="$ROOT/e2e/output"
mkdir -p "$OUT"
STARTED_STACK=""

prof_test_down() {
  if [[ -n "$STARTED_STACK" ]]; then
    if [[ -z "${KEEP_STACK:-}" ]]; then
      # Stop first, so the collected log shows the graceful shutdown and the writer's drain.
      "${COMPOSE[@]}" stop app >/dev/null 2>&1 || true
    fi
    "${COMPOSE[@]}" logs --no-color app > "$OUT/app.log" 2>&1 || true
    if [[ -z "${KEEP_STACK:-}" ]]; then
      "${COMPOSE[@]}" down --volumes --remove-orphans >/dev/null 2>&1 || true
    fi
  fi
}

# Builds the image and starts prof-test, unless E2E_BASE_URL already names a running system.
prof_test_up() {
  if [[ -n "${E2E_BASE_URL:-}" ]]; then
    return
  fi
  # A previous interrupted run may have left the stack up.
  "${COMPOSE[@]}" down --volumes --remove-orphans >/dev/null 2>&1 || true
  echo "$1: building image and starting prof-test"
  STARTED_STACK=1
  if ! "${COMPOSE[@]}" up --build --wait --wait-timeout 180; then
    echo "$1: stack failed to start; container logs follow"
    "${COMPOSE[@]}" logs --no-color > "$OUT/stack-startup.log" 2>&1 || true
    tail -50 "$OUT/stack-startup.log"
    exit 1
  fi
  export E2E_BASE_URL="http://localhost:8081"
}
