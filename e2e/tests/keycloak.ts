// The stack's Keycloak (T-046, keycloak/screenwise-realm.json). Client secrets are the realm's public
// local-only values; nothing here works against a real issuer.

export const KEYCLOAK_URL = process.env.E2E_KEYCLOAK_URL ?? "http://localhost:8181";

const SECRETS: Record<string, string> = {
  "client-a": "client-a-local-secret",
  "client-b": "client-b-local-secret",
  "client-limited": "client-limited-local-secret",
  "screenwise-ops": "screenwise-ops-local-secret",
};

/** A client-credentials access token for `clientId` carrying exactly `scopes`. */
export async function requestToken(clientId: string, scopes: string[]): Promise<string> {
  const res = await fetch(`${KEYCLOAK_URL}/realms/screenwise/protocol/openid-connect/token`, {
    method: "POST",
    headers: { "Content-Type": "application/x-www-form-urlencoded" },
    body: new URLSearchParams({
      grant_type: "client_credentials",
      client_id: clientId,
      client_secret: SECRETS[clientId] ?? "",
      scope: scopes.join(" "),
    }),
  });
  if (!res.ok) {
    throw new Error(`Keycloak refused a token for ${clientId}: ${res.status} ${await res.text()}`);
  }
  return ((await res.json()) as { access_token: string }).access_token;
}
