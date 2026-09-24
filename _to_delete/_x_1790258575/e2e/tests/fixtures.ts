import { test as base, expect, type APIRequestContext } from "@playwright/test";

/** Credentials for the e2e profile (application-e2e.yml). Never real. */
export const CLIENTS = {
  a: { id: "client-a", token: "e2e-token-client-a" },
  b: { id: "client-b", token: "e2e-token-client-b" },
} as const;

export const CONSOLE_USERS = {
  reviewer: { username: "reviewer", password: "reviewer" },
  editor: { username: "editor", password: "editor" },
} as const;

/** Synthetic tokens from data/examples. Tests never contain real offensive terms. */
export const FIXTURE = {
  benign: "Riverbank Runners Club",
  highTerm: "zzbadword society",
  highTermObfuscated: "zzb4dw0rd society",
  restricted: "zzagency official grants",
  unknown: "qwxv plonk zzyzx",
} as const;

export type Verdict = "ALLOW" | "BLOCK" | "REVIEW" | "ESCALATED";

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
