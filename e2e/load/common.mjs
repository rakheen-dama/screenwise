// Shared by the latency probe (p99.mjs) and the load test (load.mjs).

// Same request as e2e/tests/keycloak.ts (the source of truth for the realm's local secrets); an
// .mjs file cannot import the TypeScript one.
export async function keycloakToken() {
  const keycloak = process.env.E2E_KEYCLOAK_URL ?? "http://localhost:8181";
  const res = await fetch(`${keycloak}/realms/screenwise/protocol/openid-connect/token`, {
    method: "POST",
    headers: { "Content-Type": "application/x-www-form-urlencoded" },
    body: new URLSearchParams({
      grant_type: "client_credentials",
      client_id: "client-a",
      client_secret: "client-a-local-secret",
      scope: "screenwise.screen screenwise.read",
    }),
  });
  if (!res.ok) {
    console.error(`Keycloak refused a token: ${res.status}`);
    process.exit(2);
  }
  return (await res.json()).access_token;
}

// Nearest-rank percentile of an ascending array.
export function percentile(sorted, p) {
  return sorted[Math.min(sorted.length - 1, Math.max(0, Math.ceil((p / 100) * sorted.length) - 1))];
}
