import { composeTest, expect, hasProfTestDb, screen, sql, sqlWrite, test, asOps } from "../fixtures";

// Phase 1 exit criterion (T-032): a lexicon change is live on a running instance, without a restart,
// after the database itself has been restarted. Only prof-test can restart its database, so the whole
// file is skipped elsewhere. The spec ends with the stack healthy, so the other specs need no order.

interface Info {
  screenwise: {
    versions: { lexicon: number };
    snapshot: { state: string; loadedAt: string; lastCheckedAt: string; lastReloadDurationMillis: number };
  };
}

test.describe("reload after a database restart @reload", () => {
  test.skip(!hasProfTestDb, "needs the prof-test stack");
  test.setTimeout(240_000);

  test("a lexicon change is live within minutes after postgres restarts, and the app was not restarted", async ({
    request,
  }) => {
    const before = (await (await request.get("/actuator/info", { headers: asOps() })).json()) as Info;
    const term = "zzreloadterm";
    expect((await (await screen(request, `${term} gathering`)).json()).verdict).not.toBe("BLOCK");

    // --no-deps: compose would otherwise restart the app too, and the test would prove nothing.
    composeTest("restart", "--no-deps", "postgres");

    // The hot path never waits on the database: screening keeps answering from the snapshot.
    const during = await screen(request, `${term} gathering`);
    expect(during.status()).toBe(200);

    // Readiness may take up to Hikari's connection timeout to notice the database is back.
    await expect
      .poll(async () => (await request.get("/actuator/health/readiness")).status(), { timeout: 90_000, intervals: [2_000] })
      .toBe(200);
    // psql inside the container works before the app's pool has recovered; wait for both. Readiness can
    // answer 200 before the app has even noticed the restart, so postgres may still be starting here. A
    // callback that throws fails expect.poll at once (only a failed match is retried), so a psql that
    // cannot connect yet is turned into a value to poll past.
    const selectOne = () => {
      try {
        return sql("select 1");
      } catch {
        return "postgres not accepting connections yet";
      }
    };
    await expect.poll(selectOne, { timeout: 30_000, intervals: [1_000] }).toBe("1");

    const restarted = (await (await request.get("/actuator/info", { headers: asOps() })).json()) as Info;
    expect(restarted.screenwise.snapshot.loadedAt).toBe(before.screenwise.snapshot.loadedAt);

    const started = Date.now();
    sqlWrite(
      `insert into lexicon_entry (id, term, languages, category, severity, match_mode, status, provenance)
         values ('LEX-zz-9001', '${term}', '{en}', 'PROFANITY', 'HIGH', 'WHOLE_WORD', 'ACTIVE', 'e2e reload spec')
         on conflict (id) do update set status = 'ACTIVE';
       insert into lexicon_version (version, created_by, change_summary)
         select max(version) + 1, 'e2e', 'reload spec after a database restart' from lexicon_version;`,
    );

    await expect
      .poll(async () => (await (await screen(request, `${term} gathering`)).json()).verdict, {
        timeout: 120_000,
        intervals: [500],
      })
      .toBe("BLOCK");
    const elapsedMs = Date.now() - started;
    test.info().annotations.push({ type: "reload-elapsed-ms", description: String(elapsedMs) });
    expect(elapsedMs).toBeLessThan(120_000);

    const after = (await (await screen(request, `${term} gathering`)).json()) as { versions: { lexicon: number } };
    expect(after.versions.lexicon).toBeGreaterThan(before.screenwise.versions.lexicon);

    const info = (await (await request.get("/actuator/info", { headers: asOps() })).json()) as Info;
    expect(info.screenwise.versions.lexicon).toBe(after.versions.lexicon);
    expect(info.screenwise.snapshot.state).toBe("CURRENT");
    expect(info.screenwise.snapshot.loadedAt).not.toBe(before.screenwise.snapshot.loadedAt);
    expect(info.screenwise.snapshot.lastReloadDurationMillis).toBeGreaterThanOrEqual(0);
    expect(Date.parse(info.screenwise.snapshot.lastCheckedAt)).toBeGreaterThanOrEqual(Date.parse(info.screenwise.snapshot.loadedAt));
  });
});
