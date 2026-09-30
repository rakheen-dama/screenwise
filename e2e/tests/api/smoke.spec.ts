import { test, expect, asOps } from "../fixtures";

// @smoke: a quick check that the stack is up, readiness included; `./scripts/e2e.sh --grep @smoke`.
// Runs on prof-test and on prof-staging (profile prod), so health details are read with an
// operator token, the only caller that sees them outside the e2e profile.
test.describe("smoke @smoke", () => {
  test("liveness and readiness are UP", async ({ request }) => {
    const live = await request.get("/actuator/health/liveness");
    expect(live.status()).toBe(200);
    const ready = await request.get("/actuator/health/readiness", { headers: asOps() });
    expect(ready.status()).toBe(200);
    const readiness = await ready.json();
    expect(readiness.status).toBe("UP");
    // T-006: readiness includes the Postgres extension check.
    expect(readiness.components["db-extensions"].status).toBe("UP");
    expect(readiness.components["db-extensions"].details.extensions).toEqual(["pg_trgm", "vector"]);
  });

  test("info exposes the snapshot versions (T-011)", async ({ request }) => {
    const res = await request.get("/actuator/info", { headers: asOps() });
    expect(res.status()).toBe(200);
    const body = await res.json();
    // Version 1 is the empty initial data set; the start-up seed from data/examples bumps it.
    expect(body.screenwise.versions.lexicon).toBeGreaterThan(1);
    expect(body.screenwise.versions.model).toBe("none");
    // T-043: the seeded profiles, from policy_profile (policy.spec.ts may have moved default past 1).
    expect(Object.keys(body.screenwise.versions.policy).sort()).toEqual(["default", "lenient", "strict"]);
    expect(body.screenwise.versions.policy.default).toBeGreaterThan(0);
    expect(body.screenwise.versions.policy.strict).toBe(1);
    expect(body.screenwise.versions.policy.lenient).toBe(1);
    expect(body.screenwise.snapshot.state).toBe("CURRENT");
  });

  test("readiness reports the snapshot (T-011)", async ({ request }) => {
    const ready = await request.get("/actuator/health/readiness", { headers: asOps() });
    const readiness = await ready.json();
    expect(readiness.components.snapshot.status).toBe("UP");
    expect(readiness.components.snapshot.details.state).toBe("CURRENT");
  });
});
