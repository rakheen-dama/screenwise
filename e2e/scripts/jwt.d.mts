export const ISSUER: string;
export const AUDIENCE: string;
export function mintToken(clientId: string, scopes: string[], claims?: Record<string, unknown>): string;
