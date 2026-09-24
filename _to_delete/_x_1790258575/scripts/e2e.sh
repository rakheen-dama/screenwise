#!/usr/bin/env bash
# End-to-end gate: build the app image, start the prof-test stack, run the Playwright suite, tear down.
# Usage: ./scripts/e2e.sh [playwright args...]     e.g. ./scripts/e2e.sh --grep @smoke
#        E2E_BASE_URL=https://staging.example ./scripts/e2e.sh   (skip the stack, test a running system)
#        KEEP_STACK=1 ./scripts/e2e.sh                            (leave prof-test up for debugging)
set -euo pipefail
cd "$(dirname "$0")/.."
COMPOSE=(docker compose -f docker-compose.test.yml)
OUT=e2e/output
mkdir -p "$OUT"

if [[ -z "${E2E_BASE_URL:-}" ]]; then
  # A previous interrupted run may have left the stack up.
  "${COMPOSE[@]}" down --volumes --remove-orphans >/dev/null 2>&1 || true
  echo "e2e: building image and starting prof-test"
  "${COMPOSE[@]}" up --build --wait --wait-timeout 180 || {
    echo "e2e: stack failed to start; container logs follow"
    "${COMPOSE[@]}" logs --no-color > "$OUT/stack-startup.log" 2>&1 || true
    tail -50 "$OUT/stack-startup.log"
    "${COMPOSE[@]}" down --volumes --remove-orphans >/dev/null 2>&1 || true
    exit 1
  }
  export E2E_BASE_URL="http://localhost:8081"
fi

cleanup() {
  if [[ -z "${KEEP_STACK:-}" && "${E2E_BASE_URL}" == "http://localhost:8081" ]]; then
    "${COMPOSE[@]}" logs --no-color app > "$OUT/app.log" 2>&1 || true
    "${COMPOSE[@]}" down --volumes --remove-orphans >/dev/null 2>&1 || true
  fi
}
trap cleanup EXIT

cd e2e
if [[ ! -d node_modules ]]; then npm ci; fi
npx playwright install --with-deps chromium >/dev/null 2>&1 || npx playwright install chromium
npx playwright test "$@"
