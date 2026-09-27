import http from "node:http";
import type { APIResponse } from "@playwright/test";
import { test, expect, API_SCOPES, CLIENTS, FIXTURE, PROF_TEST_URL, asOps, screen } from "../fixtures";
import { createSign, generateKeyPairSync } from "node:crypto";
import { requestToken } from "../keycloak";

// T-036: tokens, scopes, tenancy, rate limits, the body cap and the actuator, against the real chain,
// with tokens from the stack's Keycloak (T-046). Expired, foreign-issuer and foreign-audience tokens
// need the issuer's key to forge, so ApiTokensTest covers them.

const bearer = (token: string) => ({ Authorization: `Bearer ${token}` });

function part(value: object): string {
  return Buffer.from(JSON.stringify(value)).toString("base64url");
}

/** A real token with its claims changed: the signature no longer matches. */
function tampered(token: string, change: Record<string, unknown>): string {
  const [header, payload, signature] = token.split(".");
  const claims = JSON.parse(Buffer.from(payload, "base64url").toString("utf8"));
  return `${header}.${part({ ...claims, ...change })}.${signature}`;
}

/** A well-formed token signed by a key Keycloak never published, naming a key id of its own. */
function foreign(token: string): string {
  const [, payload] = token.split(".");
  const { privateKey } = generateKeyPairSync("rsa", { modulusLength: 2048 });
  const input = `${part({ alg: "RS256", typ: "JWT", kid: "not-a-keycloak-key" })}.${payload}`;
  return `${input}.${createSign("RSA-SHA256").update(input).sign(privateKey).toString("base64url")}`;
}
const body = { text: FIXTURE.benign, textType: "GROUP_NAME", policyProfile: "default" };

test.describe("API security", () => {
  test("client A cannot read client B's decision: 404, not 403 (also screen.spec.ts)", async ({ request }) => {
    const b = await (await screen(request, FIXTURE.benign, "b")).json();

    const asA = await request.get(`/v1/decisions/${b.decisionId}`, { headers: bearer(CLIENTS.a.token) });
    expect(asA.status()).toBe(404);
    const asB = await request.get(`/v1/decisions/${b.decisionId}`, { headers: bearer(CLIENTS.b.token) });
    expect(asB.status()).toBe(200);
  });

  test("no token is 401 with a plain challenge; a rejected one says invalid_token and never why", async ({ request }) => {
    const none = await request.post("/v1/screen", { data: body });
    expect(none.status()).toBe(401);
    expect(none.headers()["www-authenticate"]).toBe("Bearer");
    expect(none.headers()["content-type"]).toContain("application/problem+json");
    expect((await none.json()).detail).toBe("A valid bearer token is required.");

    const real = CLIENTS.a.token;
    const rejected = [
      "not-a-jwt",
      // Changed claims all fail on the signature; the claim checks themselves are ApiTokensTest's.
      tampered(real, { aud: "another-api" }),
      tampered(real, { azp: "client-b" }),
      tampered(real, { exp: Math.floor(Date.now() / 1000) - 3600 }),
      foreign(real),
    ];
    for (const token of rejected) {
      const res = await request.post("/v1/screen", { headers: bearer(token), data: body });
      expect(res.status()).toBe(401);
      expect(res.headers()["www-authenticate"]).toBe('Bearer error="invalid_token"');
      const text = await res.text();
      expect(text).toContain("A valid bearer token is required.");
      expect(text).not.toMatch(/expired|issuer|audience|signature|client/i);
    }
  });

  test("a token without the call's scope is 403 insufficient_scope", async ({ request }) => {
    const readOnly = await requestToken("client-a", ["screenwise.read"]);
    const screenOnly = await requestToken("client-a", ["screenwise.screen"]);

    const cannotScreen = await request.post("/v1/screen", { headers: bearer(readOnly), data: body });
    expect(cannotScreen.status()).toBe(403);
    expect(cannotScreen.headers()["www-authenticate"]).toBe('Bearer error="insufficient_scope"');
    expect(cannotScreen.headers()["content-type"]).toContain("application/problem+json");

    const decision = await (await request.post("/v1/screen", { headers: bearer(screenOnly), data: body })).json();
    const cannotRead = await request.get(`/v1/decisions/${decision.decisionId}`, { headers: bearer(screenOnly) });
    expect(cannotRead.status()).toBe(403);
    const canRead = await request.get(`/v1/decisions/${decision.decisionId}`, { headers: bearer(readOnly) });
    expect(canRead.status()).toBe(200);

    // An operator's token is not a client's, and a client's does not open the actuator.
    expect((await request.post("/v1/screen", { headers: asOps(), data: body })).status()).toBe(403);
    expect((await request.get("/actuator/info", { headers: bearer(CLIENTS.a.token) })).status()).toBe(403);
  });

  test("the screening limit trips with 429 and Retry-After, then recovers; deep review has its own", async ({ request }) => {
    const limited = bearer(CLIENTS.limited.token);
    // client-limited: a bucket of 2 refilling at 1 per second (application-e2e.yml).
    let refused: APIResponse | undefined;
    for (let i = 0; i < 5 && !refused; i++) {
      const res = await request.post("/v1/screen", { headers: limited, data: { ...body, text: FIXTURE.unknown } });
      if (res.status() === 429) refused = res;
      else expect(res.status()).toBe(200);
    }
    expect(refused, "the limit never tripped").toBeDefined();
    const retryAfter = Number(refused!.headers()["retry-after"]);
    expect(Number.isInteger(retryAfter) && retryAfter >= 1).toBe(true);
    expect(refused!.headers()["content-type"]).toContain("application/problem+json");
    expect((await refused!.json()).status).toBe(429);

    // Deep review is limited separately: the screening bucket is empty, the deep-review one is not.
    const review = await (await screen(request, FIXTURE.unknown, "a")).json();
    // client-limited cannot deep-review client-a's decision (404), but the call still reaches the limiter.
    const first = await request.post(`/v1/decisions/${review.decisionId}/deep-review`, { headers: limited });
    expect(first.status()).toBe(404);
    const second = await request.post(`/v1/decisions/${review.decisionId}/deep-review`, { headers: limited });
    expect(second.status()).toBe(429);

    // Recovers within Retry-After (plus slack for a slow stack), not before it is due.
    await expect
      .poll(async () => (await request.post("/v1/screen", { headers: limited, data: body })).status(), {
        timeout: retryAfter * 1000 + 3000,
        intervals: [retryAfter * 1000, 250],
      })
      .toBe(200);
  });

  test("API responses carry the security headers", async ({ request }) => {
    const res = await screen(request, FIXTURE.benign);
    expect(res.headers()["x-content-type-options"]).toBe("nosniff");
    expect(res.headers()["x-frame-options"]).toBe("DENY");
    expect(res.headers()["cache-control"]).toContain("no-store");
  });

  test("a body over the cap is 413, declared or streamed; an anonymous one is 401 first", async ({ request }) => {
    const big = { ...body, clientRef: "x".repeat(9000) };
    const declared = await request.post("/v1/screen", { headers: bearer(CLIENTS.a.token), data: big });
    expect(declared.status()).toBe(413);
    expect(declared.headers()["content-type"]).toContain("application/problem+json");
    expect((await declared.json()).detail).toBe("The request body must be at most 8192 bytes.");

    const anonymous = await request.post("/v1/screen", { data: big });
    expect(anonymous.status()).toBe(401);

    // Chunked, with no Content-Length: only reading the body can find its size.
    const base = new URL(process.env.E2E_BASE_URL ?? PROF_TEST_URL);
    test.skip(base.protocol !== "http:", "raw chunked request needs plain http");
    const streamed = await new Promise<{ status: number; body: string }>((resolve, reject) => {
      const req = http.request(
        {
          host: base.hostname,
          port: base.port,
          method: "POST",
          path: "/v1/screen",
          headers: { ...bearer(CLIENTS.a.token), "Content-Type": "application/json", "Transfer-Encoding": "chunked" },
        },
        (res) => {
          let text = "";
          res.on("data", (chunk) => (text += chunk));
          res.on("end", () => resolve({ status: res.statusCode ?? 0, body: text }));
        },
      );
      req.on("error", reject);
      const json = JSON.stringify(big);
      for (let i = 0; i < json.length; i += 1000) req.write(json.slice(i, i + 1000));
      req.end();
    });
    expect(streamed.status).toBe(413);
    expect(JSON.parse(streamed.body).detail).toBe("The request body must be at most 8192 bytes.");
  });

  test("an anonymous form body is refused before it is read, whatever the method or path", async () => {
    // Boot's FormContentFilter would read a PUT, PATCH or DELETE form body whole, before Spring
    // Security and before the body cap: memory for anyone (security review, T-036). Stream a body
    // far larger than anything the service reads and require the answer long before it is sent.
    const base = new URL(process.env.E2E_BASE_URL ?? PROF_TEST_URL);
    test.skip(base.protocol !== "http:", "raw streamed request needs plain http");
    const total = 64 * 1024 * 1024;
    for (const [method, path] of [
      ["DELETE", "/v1/screen"],
      ["PUT", "/admin/queue"],
    ]) {
      const outcome = await new Promise<{ status: number; sentBeforeAnswer: number }>((resolve) => {
        let sent = 0;
        let settled = false;
        const settle = (status: number) => {
          if (!settled) {
            settled = true;
            resolve({ status, sentBeforeAnswer: sent });
          }
        };
        const req = http.request(
          {
            host: base.hostname,
            port: base.port,
            method,
            path,
            headers: { "Content-Type": "application/x-www-form-urlencoded", "Content-Length": String(total) },
          },
          (res) => {
            settle(res.statusCode ?? 0);
            res.resume();
            req.destroy();
          },
        );
        // A reset while still sending also means the server stopped reading.
        req.on("error", () => settle(-1));
        const chunk = Buffer.alloc(64 * 1024, "a");
        const pump = () => {
          while (!settled && sent < total) {
            sent += chunk.length;
            if (!req.write(chunk)) {
              req.once("drain", pump);
              return;
            }
          }
          if (!settled) req.end();
        };
        pump();
      });
      expect(outcome.sentBeforeAnswer, `${method} ${path}`).toBeLessThan(total / 2);
      // Deliberately loose: the console may redirect, and the server may reset while we still send.
      // What matters is the byte count above.
      expect([401, 403, 302, -1], `${method} ${path}`).toContain(outcome.status);
    }
  });

  test("the actuator needs an operator token except the two probes", async ({ request }) => {
    for (const path of ["/actuator/health/liveness", "/actuator/health/readiness"]) {
      expect((await request.get(path)).status(), path).toBe(200);
    }
    for (const path of ["/actuator/info", "/actuator/health", "/actuator/prometheus", "/actuator/env", "/actuator"]) {
      const anonymous = await request.get(path);
      expect(anonymous.status(), path).toBe(401);
    }
    // The OpenMetrics format, which carries trace-id exemplars, is behind the same rule.
    const openMetrics = await request.get("/actuator/prometheus", {
      headers: { Accept: "application/openmetrics-text; version=1.0.0" },
    });
    expect(openMetrics.status()).toBe(401);

    expect((await request.get("/actuator/info", { headers: asOps() })).status()).toBe(200);
    const scrape = await request.get("/actuator/prometheus", { headers: { ...asOps(), Accept: "text/plain" } });
    expect(scrape.status()).toBe(200);
  });

  test("the API document stays public", async ({ request }) => {
    const res = await request.get("/v3/api-docs");
    expect(res.status()).toBe(200);
    const doc = await res.json();
    expect(doc.components.securitySchemes.bearer.bearerFormat).toBe("JWT");
  });
});
