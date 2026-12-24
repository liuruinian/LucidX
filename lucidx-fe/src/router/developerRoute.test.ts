import { beforeEach, describe, expect, it, vi } from 'vitest';

const restoreSession = vi.hoisted(() => vi.fn());

vi.mock('@/stores/auth', () => ({
  useAuthStore: () => ({ restoreSession, isAuthenticated: false }),
}));

import router from './index';

describe('developer portal route', () => {
  beforeEach(() => {
    restoreSession.mockClear();
    window.scrollTo = vi.fn();
  });

  it('is public and never restores the BFF browser session', async () => {
    await router.push('/developer');
    await router.isReady();

    expect(router.currentRoute.value.name).toBe('developer');
    expect(restoreSession).not.toHaveBeenCalled();
  });
});
