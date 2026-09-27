import { composeTest, expect, hasProfTestDb, screen, sql, test, asOps } from "../fixtures";

// T-031: the importer is a command-line mode of the same jar. The spec runs it as a one-off container
// of the prof-test app image against a second synthetic data root (e2e/fixtures/seed-v2, mounted at
// /seed-v2), then proves the running service picks the change up without a restart. Only prof-test
// can run a one-off container, so the file is skipped elsewhere.

interface Info {
  screenwise: { versions: { lexicon: number } };
}

const TERM = "zzimportterm";

const REVISION = "0123456789abcdef0123456789abcdef01234567";

/** Runs the importer on a data root; throws with its output if it exits non-zero. Returns what it logged. */
function runImport(root: string, ...extra: string[]): string {
  return composeTest(
    "run", "--rm", "--no-deps", "app", `--screenwise.import=${root}`, "--operator=e2e-operator", ...extra,
  );
}

test.describe("data import command", () => {
  test.skip(!hasProfTestDb, "needs the prof-test stack");
  // Each run starts a JVM; four runs and a reload fit well inside this.
  test.setTimeout(180_000);

  test("a dry run changes nothing, an import is live without a restart, and a second import is a no-op", async ({
    request,
  }) => {
    const before = ((await (await request.get("/actuator/info", { headers: asOps() })).json()) as Info).screenwise.versions.lexicon;
    expect((await (await screen(request, `${TERM} gathering`)).json()).verdict).not.toBe("BLOCK");

    const dryRun = runImport("/seed-v2", "--dry-run");
    expect(dryRun).toContain("Dry run: nothing written");
    expect(dryRun).toContain("lexicon entries: 1 (1 new, 0 changed, 0 unchanged)");
    expect(dryRun).not.toContain(TERM);
    expect(sql(`select max(version) from lexicon_version`)).toBe(String(before));

    const imported = runImport("/seed-v2", `--revision=${REVISION}`);
    expect(imported).not.toContain(TERM);
    const version = Number(/Imported as lexicon version (\d+)/.exec(imported)?.[1]);
    expect(version).toBeGreaterThan(before);

    // The version insert notifies every instance; the snapshot reloads well inside five minutes.
    await expect
      .poll(
        async () => {
          const body = await (await screen(request, `${TERM} gathering`)).json();
          return `${body.verdict}@${body.versions.lexicon}`;
        },
        { timeout: 60_000, intervals: [500] },
      )
      .toBe(`BLOCK@${version}`);

    // Counts and ids in the audit row, never the term; the row is the importer's.
    const audit = sql(`select actor || '/' || action || ' ' || after::text from audit_log
                        where entity = 'lexicon_version:${version}'`);
    expect(audit).toContain("import/data.import");
    expect(audit).toContain("LEX-zz-0100");
    expect(audit).toContain('"operator": "e2e-operator"');
    expect(audit).toContain(`"revision": "${REVISION}"`);
    expect(audit).toMatch(/"filesSha256": "[0-9a-f]{64}"/);
    expect(audit).not.toContain(TERM);
    expect(sql(`select provenance from lexicon_entry where id = 'LEX-zz-0100'`)).toBe("import:synthetic fixture");

    const again = runImport("/seed-v2", `--revision=${REVISION}`);
    expect(again).toContain("nothing changed");
    expect(sql(`select max(version) from lexicon_version`)).toBe(String(version));

    // The root the app seeded from at start-up round-trips too: restricted names and vocabulary read
    // back from Postgres equal the files, so an unchanged tree never records a version.
    const seedAgain = runImport("/seed", `--revision=${REVISION}`);
    expect(seedAgain).toContain("nothing changed");
    expect(seedAgain).toContain("restricted names: 2 (0 new, 0 changed, 2 unchanged)");
    expect(seedAgain).toContain("vocabulary tokens: 7 (0 new, 0 changed, 7 unchanged)");
    expect(sql(`select max(version) from lexicon_version`)).toBe(String(version));
  });
});
