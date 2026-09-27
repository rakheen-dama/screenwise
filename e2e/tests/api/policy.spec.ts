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

    // Audit rows after this id are the activation's; the migration audited the seeds before it.
    const auditedBefore = sql("select coalesce(max(id), 0) from audit_log");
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
    // The database audits the activation itself: there is no application code on this path in Phase 1.
    expect(
      sql(
        `select string_agg(action || ' ' || coalesce(after->>'status', ''), ',' order by id) from audit_log
          where entity in ('policy_profile:default:${current}', 'policy_profile:default:${next}') and id > ${auditedBefore}`,
      ),
    ).toBe("policy.status RETIRED,policy.create ACTIVE");
  });

  test("a stored version's rules never change in place, never go away, and a name has one ACTIVE version", async () => {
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
    // Delete and re-insert would bring the same version back with other rules, directly or by way of DRAFT.
    expect(() => sqlWrite(`update policy_profile set status = 'DRAFT' where name = 'strict' and version = 1`)).toThrow(
      /never returns to it/,
    );
    expect(() => sqlWrite(`delete from policy_profile where name = 'strict' and version = 1`)).toThrow(
      /only a DRAFT may be deleted/,
    );
    expect(() => sqlWrite(`truncate policy_profile`)).toThrow(/cannot be truncated/);
    expect(() =>
      sqlWrite(`insert into policy_profile (name, version, rules, status) values ('Strict Two', 1, '{}', 'DRAFT')`),
    ).toThrow(/policy_profile_name/);
    expect(sql(`select status from policy_profile where name = 'strict' and version = 1`)).toBe("ACTIVE");
  });

  test("the seeds are audited, and a DRAFT, which nothing can have used, may be deleted with an audit row", async () => {
    expect(
      sql(`select string_agg(entity, ',' order by entity) from audit_log where action = 'policy.create'
             and entity in ('policy_profile:default:1', 'policy_profile:lenient:1', 'policy_profile:strict:1')`),
    ).toBe("policy_profile:default:1,policy_profile:lenient:1,policy_profile:strict:1");

    const auditedBefore = sql("select coalesce(max(id), 0) from audit_log");
    sqlWrite(
      `insert into policy_profile (name, version, rules, status)
         select 'e2e-draft', 1, rules, 'DRAFT' from policy_profile where name = 'strict' and version = 1;
       delete from policy_profile where name = 'e2e-draft';`,
    );
    expect(sql("select count(*) from policy_profile where name = 'e2e-draft'")).toBe("0");
    expect(
      sql(`select string_agg(action, ',' order by id) from audit_log
             where entity = 'policy_profile:e2e-draft:1' and id > ${auditedBefore}`),
    ).toBe("policy.create,policy.delete");
  });
});
