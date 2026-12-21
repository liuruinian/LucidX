import { createPinia, setActivePinia } from 'pinia';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { getCsrf, getSession, login, logout, refresh } from '@/api/auth';
import type { SessionResponse } from '@/types/auth';
import { useAuthStore } from './auth';

vi.mock('@/api/auth', () => ({
  getCsrf: vi.fn(),
  getSession: vi.fn(),
  login: vi.fn(),
  logout: vi.fn(),
  refresh: vi.fn(),
}));

function sessionResponse(csrfToken = 'csrf-token'): SessionResponse {
  return {
    profile: {
      userId: '10001',
      username: 'admin',
      tenantId: '1',
      tenantCode: 'platform',
      isolation: 'ROW',
      permissions: ['system:user:*'],
      roles: ['ROLE_ADMIN'],
      sessionVersion: 0,
    },
    csrfToken,
    expiresIn: 1800,
  };
}

const samplePassword = 'Aa9!' + crypto.randomUUID().slice(0, 10);

describe('auth store', () => {
  beforeEach(() => {
    window.localStorage.clear();
    setActivePinia(createPinia());
    vi.clearAllMocks();
    vi.mocked(getCsrf).mockResolvedValue({ csrfToken: 'pre-auth-csrf' });
    vi.mocked(login).mockResolvedValue(sessionResponse());
    vi.mocked(getSession).mockResolvedValue(sessionResponse());
  });

  it('stores only the BFF profile and CSRF token in memory', async () => {
    const auth = useAuthStore();

    await auth.login({ tenantCode: 'platform', username: 'admin', password: samplePassword });

    expect(getCsrf).toHaveBeenCalledTimes(1);
    expect(login).toHaveBeenCalledWith(
      { tenantCode: 'platform', username: 'admin', password: samplePassword },
      'pre-auth-csrf',
    );
    expect(auth.isAuthenticated).toBe(true);
    expect(auth.profile).toMatchObject({
      userId: '10001',
      tenantCode: 'platform',
      sessionVersion: '0',
    });
    expect(auth.csrfToken).toBe('csrf-token');
    expect(auth.hasPermission('system:user:create')).toBe(true);
    expect(auth.hasPermission('system:tenant:list')).toBe(false);
    expect(window.localStorage.getItem('lucidx-auth-session')).toBeNull();
  });

  it('reloads CSRF after automatic rotation and ignores completions after logout', async () => {
    const auth = useAuthStore();
    await auth.restoreSession();
    vi.mocked(getSession).mockResolvedValue(sessionResponse('rotated'));

    await auth.reloadSession();

    expect(auth.csrfToken).toBe('rotated');
    expect(refresh).not.toHaveBeenCalled();

    const pending = auth.reloadSession();
    auth.clearSession();
    await pending;

    expect(auth.profile).toBeNull();
    expect(auth.csrfToken).toBe('');
  });

  it('preserves the exact session version beyond JavaScript integer precision', async () => {
    const session = sessionResponse();
    session.profile.sessionVersion = '9223372036854775807';
    vi.mocked(getSession).mockResolvedValue(session);
    const auth = useAuthStore();

    await auth.restoreSession();

    expect(auth.profile?.sessionVersion).toBe('9223372036854775807');
  });

  it('remembers only non-sensitive tenant and username identifiers', async () => {
    const auth = useAuthStore();

    await auth.login({
      tenantCode: ' platform ',
      username: ' admin ',
      password: samplePassword,
      rememberIdentity: true,
    });

    expect(JSON.parse(window.localStorage.getItem('lucidx-login-identity') ?? '{}')).toEqual({
      tenantCode: 'platform',
      username: 'admin',
    });
    expect(window.localStorage.getItem('lucidx-login-identity')).not.toContain(samplePassword);
  });

  it('restores the session from the BFF cookie on a hard refresh', async () => {
    const auth = useAuthStore();

    await expect(auth.restoreSession()).resolves.toBe(true);

    expect(getSession).toHaveBeenCalledTimes(1);
    expect(auth.profile?.username).toBe('admin');
    expect(auth.csrfToken).toBe('csrf-token');
  });

  it('rotates the CSRF token when the BFF refreshes the session', async () => {
    vi.mocked(refresh).mockResolvedValue(sessionResponse('rotated-csrf'));
    const auth = useAuthStore();
    auth.profile = sessionResponse().profile;
    auth.csrfToken = 'old-csrf';

    await auth.refresh();

    expect(refresh).toHaveBeenCalledWith('old-csrf');
    expect(auth.csrfToken).toBe('rotated-csrf');
  });

  it('clears the in-memory session even when remote logout fails', async () => {
    vi.mocked(logout).mockRejectedValue(new Error('network'));
    const auth = useAuthStore();
    auth.profile = sessionResponse().profile;
    auth.csrfToken = 'csrf-token';

    await expect(auth.logout()).rejects.toThrow('network');

    expect(auth.profile).toBeNull();
    expect(auth.csrfToken).toBe('');
  });
});
