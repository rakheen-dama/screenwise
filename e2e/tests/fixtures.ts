import { execFileSync } from "node:child_process";
import { fileURLToPath } from "node:url";
import path from "node:path";
import { test as base, expect, type APIRequestContext } from "@playwright/test";

/** Every client-API scope; a spec that tests scopes asks Keycloak for its own token. */
export const API_SCOPES = ["screenwise.screen", "screenwise.read", "screenwise.appeal"];

/** Where global-setup.ts leaves the tokens it fetched, for every worker. */
export const TOKENS_ENV = "E2E_TOKENS";

export type ClientName = "a" | "b" | "ops" | "limited";

/** Keycloak client ids (keycloak/screenwise-realm.json). */
export const CLIENT_IDS: Record<ClientName, string> = {
  a: "client-a",
  b: "client-b",
  ops: "screenwise-ops",
  limited: "client-limited",
};

function client(name: ClientName) {
  return {
    id: CLIENT_IDS[name],
    get token(): string {
      const token = (JSON.parse(process.env[TOKENS_ENV] ?? "{}") as Partial<Record<ClientName, string>>)[name];
      if (!token) {
        throw new Error(`no Keycloak token for ${CLIENT_IDS[name]}: is the stack's Keycloak up? (global-setup.ts)`);
      }
      return token;
    },
  };
}

/**
 * Callers, with tokens Keycloak issued at the start of the run. `ops` reads the actuator; `limited`
 * has a tiny rate limit for security.spec.ts (application-e2e.yml). Never real.
 */
export const CLIENTS = {
  a: client("a"),
  b: client("b"),
  ops: client("ops"),
  limited: client("limited"),
};

/** Headers for an actuator call other than the two probes. */
export function asOps() {
  return { Authorization: `Bearer ${CLIENTS.ops.token}` };
}

export const CONSOLE_USERS = {
  reviewer: { username: "reviewer", password: "reviewer" },
  editor: { username: "editor", password: "editor" },
  // Also a lexicon_editor, so a spec can prove the store refuses an approver their own draft.
  approver: { username: "approver", password: "approver" },
} as const;

/** Synthetic tokens from data/examples. Tests never contain real offensive terms. */
export const FIXTURE = {
  benign: "Riverbank Runners Club",
  // LEX-zz-0003, PROFANITY LOW: passes under default, blocks under strict.
  lowTerm: "zzmild society",
  highTerm: "zzbadword society",
  highTermObfuscated: "zzb4dw0rd society",
  // A zero-width space (U+200B) splits the term; the API accepts it (only control characters are rejected).
  highTermZeroWidth: "zzbad\u200Bword society",
  restricted: "zzagency official grants",
  unknown: "qwxv plonk zzyzx",
} as const;

export type Verdict = "ALLOW" | "BLOCK" | "REVIEW" | "ESCALATED";

/** The taxonomy's categories, in order; every decision reports each one (docs/design/03-api.md). */
export const CATEGORIES = [
  "PROFANITY",
  "HATE_SPEECH",
  "INSULT",
  "HARASSMENT_OR_ABUSE",
  "SEXUAL",
  "VIOLENCE_OR_THREAT",
  "GRAPHIC",
  "INCITEMENT_POLITICAL",
  "HARMFUL_ACCUSATION",
  "CRIMINAL_AFFILIATION",
  "SCAM_OR_IMPERSONATION",
  "RESTRICTED_NAME",
] as const;

export const SEVERITIES = ["NONE", "LOW", "MEDIUM", "HIGH", "SEVERE"] as const;

export interface ScreenResponse {
  decisionId: string;
  verdict: Verdict;
  confidence: number;
  categories: { category: string; target?: string; score: number; severity: string }[];
  reasonCodes: string[];
  recommendedAction: string;
  versions: { lexicon: number; model: string; policy: number };
}

export async function screen(
  request: APIRequestContext,
  text: string,
  client: keyof typeof CLIENTS = "a",
  extra: Record<string, unknown> = {},
) {
  const res = await request.post("/v1/screen", {
    headers: { Authorization: `Bearer ${CLIENTS[client].token}` },
    data: { text, textType: "GROUP_NAME", policyProfile: "default", ...extra },
  });
  return res;
}

/**
 * True when the suite targets prof-test, so persistence can be checked. False when it runs against
 * another system (E2E_BASE_URL pointing elsewhere): the API assertions still run, the database ones
 * are skipped and noted on the test. Targeting prof-test without its database is an error, never
 * a silent skip.
 */
export const PROF_TEST_URL = "http://localhost:8081";

export const hasProfTestDb: boolean = (() => {
  if ((process.env.E2E_BASE_URL ?? PROF_TEST_URL) !== PROF_TEST_URL) {
    return false;
  }
  try {
    execFileSync("docker", ["inspect", "--format", "{{.State.Running}}", "prof-test-postgres"], {
      stdio: "pipe",
    });
    return true;
  } catch {
    throw new Error("e2e targets prof-test but the prof-test-postgres container is not reachable through docker");
  }
})();

/** Runs database checks only against prof-test; elsewhere records on the test that they were skipped. */
export async function onProfTestDb(check: () => Promise<void> | void) {
  if (hasProfTestDb) {
    await check();
  } else {
    base.info().annotations.push({ type: "skipped-db-check", description: "no prof-test database" });
  }
}

/**
 * Runs one query in a read-only transaction in the prof-test database and returns the first column of the first row.
 * Only for proving that something was persisted; specs talk to the app through its API. Needs the
 * stack started by scripts/e2e.sh (the container name is fixed in docker-compose.test.yml).
 */
export function sql(query: string): string {
  return execFileSync(
    "docker",
    ["exec", "-e", "PGOPTIONS=-c default_transaction_read_only=on", "prof-test-postgres", "psql", "-U", "screenwise", "-d", "screenwise", "-tAc", query],
    { encoding: "utf8" },
  ).trim();
}

/**
 * Runs one statement in the prof-test database with write access and returns the first column of the
 * first row. Only for setting up state a spec cannot create through the API (a lexicon version, a
 * decision dated in the past); specs still prove behaviour through the API. Needs the stack started
 * by scripts/e2e.sh.
 */
export function sqlWrite(statement: string): string {
  if (!hasProfTestDb) {
    throw new Error("sqlWrite needs the prof-test stack");
  }
  return execFileSync(
    "docker",
    // -q drops command tags ("INSERT 0 1"), so a RETURNING value comes back on its own.
    ["exec", "prof-test-postgres", "psql", "-U", "screenwise", "-d", "screenwise", "-v", "ON_ERROR_STOP=1", "-qtAc", statement],
    { encoding: "utf8" },
  ).trim();
}

/**
 * Runs a docker compose command against the prof-test stack (restart, pause, unpause...). Specs use it
 * to disturb the database on purpose; they must leave the stack healthy before they end, because
 * later specs share it. Only meaningful on prof-test; elsewhere it throws.
 */
export function composeTest(...args: string[]): string {
  if (!hasProfTestDb) {
    throw new Error("composeTest needs the prof-test stack");
  }
  const composeFile = path.resolve(path.dirname(fileURLToPath(import.meta.url)), "../../docker-compose.test.yml");
  return execFileSync("docker", ["compose", "-f", composeFile, ...args], { encoding: "utf8" }).trim();
}

/** A decision id as the API returns it; checked before it goes into SQL. */
export function uuid(value: string): string {
  expect(value).toMatch(/^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/);
  return value;
}

export const test = base.extend<{ screenText: (text: string) => Promise<ScreenResponse> }>({
  screenText: async ({ request }, use) => {
    await use(async (text) => {
      const res = await screen(request, text);
      expect(res.ok(), `screen failed: ${res.status()} ${await res.text()}`).toBeTruthy();
      return (await res.json()) as ScreenResponse;
    });
  },
});

export { expect };
