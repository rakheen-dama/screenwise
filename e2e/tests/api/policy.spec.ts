import { asOps, expect, FIXTURE, hasProfTestDb, screen, sql, sqlWrite, test, type ScreenResponse } from "../fixtures";
import type { APIRequestContext } from "@playwright/test";

// T-043: policy profiles are rows in policy_profile. Activating a new version is a database operation in
// Phase 1 (docs/runbook/operations.md, Policy profiles) and is live on a running instance without a
// restart. The spec only renumbers default (the new version copies the current rules), so no other
// spec's verdicts change; specs that read default's version take it from /actuator/info.

interface Info {
  screenwise: {
    versions: { lexicon: number; policy: Record<string, number> };
    snapshot: { state: string; loadedAt: string };
  };
}

async function info(request: APIRequestContext): Promise<Info> {
  return (await (await request.get("/actuator/info", { headers: asOps() })).json()) as Info;
}

async function policyVersion(request: APIRequestContext): Promise<number> {
  const res = await screen(request, FIXTURE.benign);
  expect(res.status()).toBe(200);
  return ((await res.json()) as ScreenResponse).versions.policy;
}

test.describe("policy profiles as data", () => {
  test.skip(!hasProfTestDb, "needs the prof-test stack");

  test("activating a new default version changes versions.policy within seconds, without a restart", async ({
    request,
  }) => {
    const before = await info(request);
    const current = before.screenwise.versions.policy.default;
    const next = current + 1;
    expect(await policyVersion(request)).toBe(current);

    const started = Date.now();
    // One psql -c string runs as one transaction: retire the old version and insert the new one together.
    sqlWrite(
      `update policy_profile set status = 'RETIRED' where name = 'default' and status = 'ACTIVE';
       insert into policy_profile (name, version, rules, status)
         select name, ${next}, rules, 'ACTIVE' from policy_profile where name = 'default' and version = ${current};`,
    );

    // Well inside the 60 s fallback poll: only the policy_profile notification explains a reload this fast.
    await expect.poll(() => policyVersion(request), { timeout: 15_000, intervals: [250] }).toBe(next);
    test.info().annotations.push({ type: "policy-reload-elapsed-ms", description: String(Date.now() - started) });

    const after = await info(request);
    expect(after.screenwise.versions.policy).toEqual({ ...before.screenwise.versions.policy, default: next });
    expect(after.screenwise.versions.lexicon).toBe(before.screenwise.versions.lexicon);
    expect(after.screenwise.snapshot.state).toBe("CURRENT");
    expect(after.screenwise.snapshot.loadedAt).not.toBe(before.screenwise.snapshot.loadedAt);
    expect(sql(`select status from policy_profile where name = 'default' and version = ${current}`)).toBe("RETIRED");
  });

  test("a stored version's rules never change in place, and a name has one ACTIVE version", async () => {
    expect(() => sqlWrite(`update policy_profile set rules = '{}' where name = 'strict' and version = 1`)).toThrow(
      /only status may change/,
    );
    expect(() =>
      sqlWrite(
        `insert into policy_profile (name, version, rules, status)
           select name, 2, rules, 'ACTIVE' from policy_profile where name = 'strict' and version = 1`,
      ),
    ).toThrow(/policy_profile_one_active/);
    expect(() =>
      sqlWrite(`update policy_profile set status = 'LIVE' where name = 'strict' and version = 1`),
    ).toThrow(/policy_profile_status/);
    expect(sql(`select status from policy_profile where name = 'strict' and version = 1`)).toBe("ACTIVE");
  });
});
