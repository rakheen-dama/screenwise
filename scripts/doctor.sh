#!/usr/bin/env bash
# Checks that this machine can run the dev and test stacks. Reports; never installs or fixes anything.
# Usage: ./scripts/doctor.sh [--no-stack]
#   --no-stack  do not start prof-dev to check the Postgres extensions
# If prof-dev is not running, the doctor starts it (saying so), checks it, and removes its containers again.
# What each failure means and how to fix it: docs/runbook/prerequisites.md
set -uo pipefail
cd "$(dirname "$0")/.." || exit 1
ok=0; bad=0
pass() { echo "  ok   $1"; ok=$((ok+1)); }
fail() { echo "  FAIL $1"; bad=$((bad+1)); }
info() { echo "  info $1"; }

usage() { echo "usage: $0 [--no-stack]" >&2; exit 2; }
stack=1
[[ $# -gt 1 ]] && usage
case "${1:-}" in
  "") ;;
  --no-stack) stack=0 ;;
  *) usage ;;
esac

echo "screenwise doctor"
v=$(java -version 2>&1 | grep -oE 'version "[0-9]+' | grep -oE '[0-9]+' || true)
[[ "${v:-0}" -ge 25 ]] && pass "java $v" || fail "java 25 required (found ${v:-none})"
if [[ -x ./mvnw ]]; then pass "maven wrapper present"; elif command -v mvn >/dev/null; then pass "mvn on PATH (no ./mvnw: run 'mvn -N wrapper:wrapper')"; else fail "maven not found"; fi
nv=$(node -v 2>/dev/null | grep -oE '[0-9]+' | head -1 || true)
[[ "${nv:-0}" -ge 22 ]] && pass "node $nv" || fail "node 22+ required for the e2e project (found ${nv:-none})"
command -v gh >/dev/null && pass "gh cli" || fail "gh cli missing (needed for PRs)"
command -v python3 >/dev/null && pass "python3" || fail "python3 missing (scripts/tasks.py)"

# Everything after this needs the daemon; with it down, the one failure should name Docker.
docker_up=0; compose_up=0
if ! command -v docker >/dev/null; then
  fail "docker not installed"
elif ! docker info >/dev/null 2>&1; then
  fail "docker is not running (start Docker Desktop or the docker daemon)"
else
  docker_up=1; pass "docker running"
  if docker compose version >/dev/null 2>&1; then compose_up=1; pass "docker compose v2"; else fail "docker compose v2 missing"; fi
fi

# 0: something listens on the port; 1: nothing does; 2: no tool to tell.
# ss first: on Linux a non-root lsof sees only the caller's own processes. macOS has no ss.
listening() {
  if command -v ss >/dev/null; then [[ -n "$(ss -ltnH "sport = :$1" 2>/dev/null)" ]]
  elif command -v lsof >/dev/null; then lsof -iTCP:"$1" -sTCP:LISTEN >/dev/null 2>&1
  else return 2; fi
}
for p in 5432 5433 5434 8081 8082 8092 8180 8181 8182; do
  listening "$p"; rc=$?
  if [[ $rc -eq 2 ]]; then fail "port $p not checked (install lsof or ss)"
  elif [[ $rc -ne 0 ]]; then pass "port $p free"
  elif [[ $docker_up -eq 0 ]]; then fail "port $p in use (owner unknown: docker is not running)"
  elif docker ps --format '{{.Names}} {{.Ports}}' | grep -qE "^prof-(dev|test|staging)-[^ ]+ .*:$p->"; then
    pass "port $p in use by a prof- stack"
  else fail "port $p in use by something else"; fi
done

# Pinned so COMPOSE_FILE or COMPOSE_PROJECT_NAME in the environment cannot point this at another stack.
dev() { docker compose -p prof-dev -f docker-compose.yml "$@"; }

check_extensions() {
  local n
  if ! n=$(docker exec prof-dev-postgres psql -U screenwise -d screenwise -tAc \
    "select count(*) from pg_extension where extname in ('pg_trgm','vector')" 2>/dev/null); then
    fail "prof-dev extension query failed (see: docker compose -p prof-dev -f docker-compose.yml logs postgres)"
  elif [[ "${n//[[:space:]]/}" == "2" ]]; then
    pass "prof-dev postgres has pg_trgm and vector"
  else
    fail "prof-dev postgres missing extensions (reset with: docker compose -p prof-dev -f docker-compose.yml down -v && docker compose -p prof-dev -f docker-compose.yml up --wait)"
  fi
}
if [[ $docker_up -eq 0 ]]; then
  info "prof-dev extension check skipped: docker is not running"
elif docker ps --format '{{.Names}}' | grep -q '^prof-dev-postgres$'; then
  check_extensions
elif [[ $stack -eq 0 ]]; then
  info "prof-dev extension check skipped (--no-stack)"
elif [[ $compose_up -eq 0 ]]; then
  info "prof-dev extension check skipped: docker compose v2 is missing"
else
  info "prof-dev not running; starting it to check the extensions (docker compose up --wait)"
  trap 'dev down >/dev/null 2>&1; exit 130' INT TERM
  if dev up --wait --wait-timeout 120 >/dev/null 2>&1; then
    check_extensions
  else
    fail "prof-dev did not become healthy (see: docker compose -p prof-dev -f docker-compose.yml logs postgres)"
  fi
  info "removing the prof-dev containers again (data volume kept)"
  dev down >/dev/null 2>&1 || true
  trap - INT TERM
fi

echo "$ok ok, $bad failed"
[[ $bad -eq 0 ]]
