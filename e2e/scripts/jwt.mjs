// Mints RS256 access tokens as the prof-test stack's issuer would, with the per-run key from
// keygen.mjs. The issuer and audience match application-e2e.yml. Test-only: this key signs for
// nothing but a prof-test stack started with its public half.

import { createSign } from "node:crypto";
import { readFileSync } from "node:fs";
import { dirname, join } from "node:path";
import { fileURLToPath } from "node:url";

export const ISSUER = "https://issuer.prof-test.invalid";
export const AUDIENCE = "screenwise-api";

const KEY_FILE = join(dirname(fileURLToPath(import.meta.url)), "..", ".jwt", "private.pem");

function base64url(value) {
  return Buffer.from(typeof value === "string" ? value : JSON.stringify(value)).toString("base64url");
}

/**
 * A signed token for `clientId` with `scopes`. `claims` overrides or adds claims (null removes one),
 * so a spec can make an expired or foreign token.
 */
export function mintToken(clientId, scopes, claims = {}) {
  const now = Math.floor(Date.now() / 1000);
  const payload = {
    iss: ISSUER,
    aud: AUDIENCE,
    sub: `service-account-${clientId}`,
    client_id: clientId,
    scope: scopes.join(" "),
    iat: now,
    exp: now + 3600,
    ...claims,
  };
  for (const [name, value] of Object.entries(payload)) {
    if (value === null) delete payload[name];
  }
  const signingInput = `${base64url({ alg: "RS256", typ: "JWT" })}.${base64url(payload)}`;
  const signature = createSign("RSA-SHA256").update(signingInput).sign(readFileSync(KEY_FILE, "utf8"));
  return `${signingInput}.${signature.toString("base64url")}`;
}
