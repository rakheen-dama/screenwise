import { existsSync, mkdirSync, readFileSync, writeFileSync } from "node:fs";
import { fileURLToPath } from "node:url";
import path from "node:path";
import { test, expect } from "../fixtures";

const ROOT = path.resolve(path.dirname(fileURLToPath(import.meta.url)), "../../..");
/** The reviewed contract. Later API tasks update it with their endpoints. */
const COMMITTED = path.join(ROOT, "docs/api/openapi.yaml");
/** Where a drifted document is left for review; CI publishes e2e/output with its reports. */
const SERVED_COPY = path.join(ROOT, "e2e/output/openapi.yaml");

/** Line endings and trailing whitespace are not the contract; everything else is (keys are sorted by the app). */
function normalise(yaml: string): string {
  return (
    yaml
      .replace(/\r\n/g, "\n")
      .split("\n")
      .map((line) => line.trimEnd())
      .join("\n")
      .trimEnd() + "\n"
  );
}

test.describe("OpenAPI", () => {
  test("the served document is the committed docs/api/openapi.yaml", async ({ request }) => {
    // The suite sends Accept: application/json by default (playwright.config.ts); the YAML form has its own type.
    const res = await request.get("/v3/api-docs.yaml", { headers: { Accept: "application/vnd.oai.openapi" } });
    expect(res.status()).toBe(200);
    const served = normalise(await res.text());
    if (process.env.OPENAPI_UPDATE) {
      writeFileSync(COMMITTED, served);
    }
    const committed = existsSync(COMMITTED) ? normalise(readFileSync(COMMITTED, "utf8")) : "";
    if (served !== committed) {
      mkdirSync(path.dirname(SERVED_COPY), { recursive: true });
      writeFileSync(SERVED_COPY, served);
    }
    expect(
      served,
      "the served API document differs from docs/api/openapi.yaml: review e2e/output/openapi.yaml and commit it, " +
        "or run OPENAPI_UPDATE=1 ./scripts/e2e.sh --grep OpenAPI",
    ).toBe(committed);
  });

  test("the document at /v3/api-docs describes the client calls without a token", async ({ request }) => {
    const res = await request.get("/v3/api-docs");
    expect(res.status()).toBe(200);
    const doc = await res.json();
    expect(Object.keys(doc.paths).sort()).toEqual([
      "/v1/decisions/{id}",
      "/v1/decisions/{id}/appeal",
      "/v1/decisions/{id}/deep-review",
      "/v1/screen",
      "/v1/taxonomy",
    ]);
    expect(doc.components.securitySchemes.bearer.scheme).toBe("bearer");
    // The client id comes from the token; it must never be documented as something a client sends.
    const params = JSON.stringify(doc.paths["/v1/screen"].post.parameters ?? []);
    expect(params).not.toContain("za.co.screenwise");
    expect(params).not.toContain("ClientId");
    expect(JSON.stringify(doc)).not.toContain("zzbadword");
    // Errors are documented as problem details, and the document names no host.
    expect(Object.keys(doc.paths["/v1/screen"].post.responses).sort()).toEqual(
      ["200", "400", "401", "403", "406", "413", "415", "429", "503"],
    );
    expect(doc.servers).toEqual([{ url: "/" }]);
  });
});
