import { API_SCOPES, TOKENS_ENV, type ClientName, CLIENT_IDS } from "./fixtures";
import { requestToken } from "./keycloak";

/**
 * Fetches one token per test client from Keycloak before the suite, so specs read them synchronously
 * (fixtures.ts). Tokens live 10 hours (Keycloak's session cap) (the realm's setting), longer than any run or UI session. If Keycloak is not reachable (a run
 * against another system), nothing is fetched and a spec that needs a token fails when it asks.
 */
export default async function globalSetup() {
  const scopes: Record<ClientName, string[]> = {
    a: API_SCOPES,
    b: API_SCOPES,
    limited: API_SCOPES,
    ops: ["screenwise.ops"],
  };
  try {
    const tokens: Partial<Record<ClientName, string>> = {};
    for (const name of Object.keys(scopes) as ClientName[]) {
      tokens[name] = await requestToken(CLIENT_IDS[name], scopes[name]);
    }
    process.env[TOKENS_ENV] = JSON.stringify(tokens);
  } catch (e) {
    console.warn(`e2e: no Keycloak tokens (${(e as Error).message})`);
  }
}
