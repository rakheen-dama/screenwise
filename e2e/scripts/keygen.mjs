// Makes a fresh RSA key pair for the prof-test stack's token issuer, in e2e/.jwt/ (git-ignored,
// never uploaded with CI artefacts). scripts/e2e.sh runs it before starting the stack; the app reads
// the public half (docker-compose.test.yml mounts it), and jwt.mjs signs test tokens with the
// private half. A new pair every run means no signing key ever lives in the repository.
//
//   node e2e/scripts/keygen.mjs            # replace the pair
//   node e2e/scripts/keygen.mjs --keep     # only if none exists (to start prof-test by hand)

import { generateKeyPairSync } from "node:crypto";
import { existsSync, mkdirSync, writeFileSync } from "node:fs";
import { dirname, join } from "node:path";
import { fileURLToPath } from "node:url";

export const KEY_DIR = join(dirname(fileURLToPath(import.meta.url)), "..", ".jwt");

const keep = process.argv.includes("--keep");
if (keep && existsSync(join(KEY_DIR, "private.pem")) && existsSync(join(KEY_DIR, "public.pem"))) {
  process.exit(0);
}
const { publicKey, privateKey } = generateKeyPairSync("rsa", {
  modulusLength: 2048,
  publicKeyEncoding: { type: "spki", format: "pem" },
  privateKeyEncoding: { type: "pkcs8", format: "pem" },
});
mkdirSync(KEY_DIR, { recursive: true });
writeFileSync(join(KEY_DIR, "private.pem"), privateKey, { mode: 0o600 });
writeFileSync(join(KEY_DIR, "public.pem"), publicKey, { mode: 0o644 });
