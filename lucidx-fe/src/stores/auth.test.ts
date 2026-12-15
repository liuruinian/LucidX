import { createPinia, setActivePinia } from 'pinia';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { login, logout, refresh } from '@/api/auth';
import type { TokenResponse } from '@/types/auth';
import { useAuthStore } from './auth';

vi.mock('@/api/auth', () => ({
  login: vi.fn(),
  logout: vi.fn(),
  refresh: vi.fn(),
}));

function createToken(overrides: Record<string, unknown> = {}) {
  const header = btoa(JSON.stringify({ alg: 'RS256', typ: 'JWT' }));
  const payload = btoa(
    JSON.stringify({
      sub: '10001',
      tenant_id: '1',
      tenant_code: 'platform',
      isolation: 'ROW',
      permissions: ['system:user:*'],
      roles: ['ROLE_ADMIN'],
      tsv: 0,
      exp: Math.floor(Date.now() / 1000) + 3600,
      ...overrides,
    }),
  );
  return `${header}.${payload}.signature`;
}

function tokenResponse(overrides: Partial<TokenResponse> = {}): TokenResponse {
  return {
    access_token: createToken(),
    refresh_token: 'refresh-token',
    token_type: 'Bearer',
    expires_in: 7200,
    ...overrides,
  };
}

describe('auth store', () => {
  beforeEach(() => {
    window.localStorage.clear();
    setActivePinia(createPinia());
    vi.clearAllMocks();
  });

  it('stores the session and derives profile and wildcard permissions', async () => {
    vi.mocked(login).mockResolvedValue(tokenResponse());
    const auth = useAuthStore();

    await auth.login({ tenantCode: 'platform', username: 'admin', password: 'secret' });

    expect(auth.isAuthenticated).toBe(true);
    expect(auth.profile).toMatchObject({
      userId: '10001',
      username: 'admin',
      tenantId: '1',
      tenantCode: 'platform',
      sessionVersion: 0,
    });
    expect(auth.hasPermission('system:user:create')).toBe(true);
    expect(auth.hasPermission('system:tenant:list')).toBe(false);
    expect(window.localStorage.getItem('lucidx-auth-session')).toContain('refresh-token');
  });

  it('refreshes tokens while preserving a missing refresh token', async () => {
    vi.mocked(refresh).mockResolvedValue(tokenResponse({ refresh_token: undefined }));
    const auth = useAuthStore();
    auth.accessToken = createToken();
    auth.refreshToken = 'refresh-token';

    await auth.refresh();

    expect(refresh).toHaveBeenCalledWith('refresh-token');
    expect(auth.refreshToken).toBe('refresh-token');
  });

  it('clears the local session even when remote logout fails', async () => {
    vi.mocked(logout).mockRejectedValue(new Error('network'));
    const auth = useAuthStore();
    auth.accessToken = createToken();
    auth.refreshToken = 'refresh-token';

    await expect(auth.logout()).rejects.toThrow('network');

    expect(auth.accessToken).toBe('');
    expect(auth.refreshToken).toBe('');
    expect(auth.profile).toBeNull();
  });
});
