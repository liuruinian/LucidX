export function decodeJwt<T>(token: string): T | null {
  try {
    const payload = token.split('.')[1];
    if (!payload) return null;
    const normalized = payload.replace(/-/g, '+').replace(/_/g, '/');
    const binary = atob(normalized);
    const bytes = Uint8Array.from(binary, (character) => character.charCodeAt(0));
    return JSON.parse(new TextDecoder().decode(bytes)) as T;
  } catch {
    return null;
  }
}

export function isJwtExpired(token: string, skewSeconds = 0): boolean {
  const claims = decodeJwt<{ exp?: number }>(token);
  if (!claims || typeof claims.exp !== 'number') return true;
  return claims.exp * 1000 <= Date.now() + skewSeconds * 1000;
}
