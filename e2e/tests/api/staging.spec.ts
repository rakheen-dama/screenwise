import { test, expect, asOps, CLIENTS } from "../fixtures";

// @staging (T-039): the production-like settings, proven on prof-staging. The proxy
// (deploy/staging/nginx.conf) stands in for the TLS-terminating load balancer and routes the client
// API only; E2E_BASE_URL is the app's direct port, as an orchestrator's probes reach it.
// scripts/e2e.sh runs this after a full run; by hand:
//   E2E_BASE_URL=http://localhost:8082 E2E_KEYCLOAK_URL=http://localhost:8182 \
//   E2E_PROXY_URL=http://localhost:8092 npx playwright test --grep "@smoke|@staging"
const PROXY = process.env.E2E_PROXY_URL;

test.describe("production-like deployment @staging", () => {
  test.skip(!PROXY, "needs prof-staging's proxy (E2E_PROXY_URL)");

  test("the client API answers through the proxy, with HSTS", async ({ request }) => {
    const res = await request.get(`${PROXY}/v1/taxonomy`, {
      headers: { Authorization: `Bearer ${CLIENTS.a.token}` },
    });
    expect(res.status()).toBe(200);
    // The proxy said https, the app believed it (forward-headers-strategy native), so the request
    // was secure and Spring Security added HSTS.
    expect(res.headers()["strict-transport-security"]).toContain("max-age=");
  });

  test("the console and the actuator are not reachable through the proxy", async ({ request }) => {
    for (const path of ["/admin", "/admin/login", "/actuator/health", "/actuator/info"]) {
      const res = await request.get(`${PROXY}${path}`, { maxRedirects: 0 });
      expect(res.status(), path).toBe(404);
    }
  });

  test("readiness shows its details to an operator only", async ({ request }) => {
    const anonymous = await (await request.get("/actuator/health/readiness")).json();
    expect(anonymous.status).toBe("UP");
    expect(anonymous.components).toBeUndefined();

    const operator = await (await request.get("/actuator/health/readiness", { headers: asOps() })).json();
    expect(operator.components.snapshot.status).toBe("UP");
  });

  test("behind https the session cookie is Secure and HSTS is sent", async ({ request }) => {
    // Direct to the app, as the proxy would call it. The login page stores its CSRF token in a new
    // session, so it sets the cookie.
    const res = await request.get("/admin/login", {
      headers: { "X-Forwarded-Proto": "https", Accept: "text/html" },
      maxRedirects: 0,
    });
    expect(res.status()).toBe(200);
    const cookie = res.headersArray().find((h) => h.name.toLowerCase() === "set-cookie" && h.value.startsWith("JSESSIONID="));
    expect(cookie?.value).toMatch(/;\s*Secure/i);
    expect(cookie?.value).toMatch(/;\s*HttpOnly/i);
    expect(res.headers()["strict-transport-security"]).toContain("max-age=");
  });

  test("plain http gets no HSTS, and the cookie stays Secure", async ({ request }) => {
    const res = await request.get("/admin/login", { headers: { Accept: "text/html" }, maxRedirects: 0 });
    expect(res.status()).toBe(200);
    expect(res.headers()["strict-transport-security"]).toBeUndefined();
    const cookie = res.headersArray().find((h) => h.name.toLowerCase() === "set-cookie" && h.value.startsWith("JSESSIONID="));
    expect(cookie?.value).toMatch(/;\s*Secure/i);
  });
});
