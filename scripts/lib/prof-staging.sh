# Image scan and the prof-staging stack for scripts/e2e.sh (T-039). Source it after prof-test.sh,
# which sets ROOT and OUT. Call prof_staging_down from the EXIT trap.

# Grype, pinned by digest (v0.119.0-nonroot, 2026-09-17). Nothing updates this pin automatically:
# Dependabot's docker ecosystem watches the Dockerfile only, so bump it by hand when Boot moves,
# like the pom's overrides. Its vulnerability database is downloaded on every run, so the
# advisories are current even when the scanner is not.
GRYPE_IMAGE="anchore/grype:v0.119.0-nonroot@sha256:946f9705680946f07250059edc4fbdc11c8e948055fe30c99e6f3e239d5e7ab3"

# Fails when the image carries a critical advisory that has a fix: in the base image's packages or
# in any jar inside the application jar, Tomcat's overridden version included. Unfixed advisories
# are listed but do not fail the run, because nothing can be done about them yet.
scan_image() {
  local image="$1"
  echo "scan: $image with $GRYPE_IMAGE"
  # Outside e2e/output, which CI uploads: the archive is hundreds of MB. Read-only to the scanner.
  SCAN_DIR="$(mktemp -d)"
  docker save "$image" -o "$SCAN_DIR/image.tar"
  chmod -R a+rX "$SCAN_DIR"
  local status=0
  docker run --rm -v "$SCAN_DIR:/scan:ro" "$GRYPE_IMAGE" docker-archive:/scan/image.tar \
    --only-fixed --fail-on critical -o table || status=$?
  rm -rf "$SCAN_DIR"
  SCAN_DIR=""
  return "$status"
}

# -p as well as the file's name: a COMPOSE_PROJECT_NAME in the environment would otherwise win, and
# the teardown's down --volumes could then hit another stack.
STAGING_COMPOSE=(docker compose -p prof-staging -f "$ROOT/docker-compose.staging.yml")
STAGING_STARTED=""
SCAN_DIR=""

prof_staging_down() {
  if [[ -n "$SCAN_DIR" ]]; then
    rm -rf "$SCAN_DIR"
  fi
  if [[ -n "$STAGING_STARTED" ]]; then
    if [[ -z "${KEEP_STACK:-}" ]]; then
      "${STAGING_COMPOSE[@]}" stop app >/dev/null 2>&1 || true
    fi
    "${STAGING_COMPOSE[@]}" logs --no-color app > "$OUT/staging-app.log" 2>&1 || true
    if [[ -z "${KEEP_STACK:-}" ]]; then
      "${STAGING_COMPOSE[@]}" down --volumes --remove-orphans >/dev/null 2>&1 || true
    fi
  fi
}

staging_failed() {
  echo "staging: $1; container logs follow"
  "${STAGING_COMPOSE[@]}" logs --no-color > "$OUT/staging-startup.log" 2>&1 || true
  tail -50 "$OUT/staging-startup.log"
  exit 1
}

# Starts prof-staging from an existing image the way docs/runbook/deploy.md deploys: the app
# migrates the schema, the import command loads data/examples, and only then is it ready.
prof_staging_up() {
  export SCREENWISE_IMAGE="$1"
  # Throwaway credentials for this run: staging takes them from the environment, never from a file.
  export STAGING_DB_PASSWORD="${STAGING_DB_PASSWORD:-$(openssl rand -hex 16)}"
  export STAGING_KEYCLOAK_ADMIN_PASSWORD="${STAGING_KEYCLOAK_ADMIN_PASSWORD:-$(openssl rand -hex 16)}"
  "${STAGING_COMPOSE[@]}" down --volumes --remove-orphans >/dev/null 2>&1 || true
  echo "staging: starting prof-staging with $SCREENWISE_IMAGE"
  STAGING_STARTED=1
  "${STAGING_COMPOSE[@]}" up -d --wait --wait-timeout 180 postgres keycloak || staging_failed "postgres or keycloak did not start"
  "${STAGING_COMPOSE[@]}" up -d --no-build app proxy || staging_failed "app did not start"
  # Live means Flyway has run; ready waits for data. Polled here rather than with compose --wait,
  # which gives up once the container's healthcheck has called it unhealthy, as readiness is DOWN
  # by design until the import.
  staging_poll liveness "app not live after 180 s"
  "${STAGING_COMPOSE[@]}" run --rm --no-deps app --screenwise.import=/data --operator=e2e-staging \
    --revision="$(git -C "$ROOT" rev-parse HEAD)" || staging_failed "import failed"
  staging_poll readiness "app not ready 180 s after the import"
}

staging_poll() {
  local tries=0
  until curl -fsS --max-time 5 -o /dev/null "http://localhost:8082/actuator/health/$1"; do
    tries=$((tries + 1))
    [[ $tries -lt 90 ]] || staging_failed "$2"
    sleep 2
  done
}
