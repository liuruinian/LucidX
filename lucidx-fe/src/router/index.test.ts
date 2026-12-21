import { createPinia, setActivePinia } from 'pinia';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { useAuthStore } from '@/stores/auth';
import router, { setNavigationLoader } from './index';
import { loadDemoNavigation } from './demoNavigation';

function authenticate() {
  const auth = useAuthStore();
  auth.profile = {
    userId: '10001',
    username: 'admin',
    tenantId: '1',
    tenantCode: 'platform',
    isolation: 'ROW',
    permissions: ['system:tenant:list'],
    roles: ['ROLE_ADMIN'],
    sessionVersion: 0,
  };
  auth.csrfToken = 'csrf-token';
}

describe('router navigation guard', () => {
  beforeEach(() => {
    window.localStorage.clear();
    window.sessionStorage.clear();
    window.scrollTo = vi.fn();
    setActivePinia(createPinia());
    vi.clearAllMocks();
    authenticate();
  });

  it('registers demo navigation before resolving a dynamic path', async () => {
    setNavigationLoader(loadDemoNavigation);

    await router.push('/system/tenant');

    expect(router.currentRoute.value.name).toBe('system:tenant');
    expect(router.currentRoute.value.meta.title).toBe('租户管理');
  });

  it('rebuilds a hard-refresh path from the session cache', async () => {
    const navTree = await loadDemoNavigation();
    window.sessionStorage.setItem('lucidx-menu-cache', JSON.stringify({ navTree, loaded: true }));
    setActivePinia(createPinia());
    authenticate();
    setNavigationLoader(async () => {
      throw new Error('cache hit should not reload navigation');
    });

    await router.push('/system/user');

    expect(router.currentRoute.value.name).toBe('system:user');
  });

  it('redirects unauthenticated users to login with a redirect query', async () => {
    const auth = useAuthStore();
    auth.clearSession();
    vi.spyOn(auth, 'restoreSession').mockResolvedValue(false);

    await router.push('/system/tenant');

    expect(router.currentRoute.value.name).toBe('login');
    expect(router.currentRoute.value.query.redirect).toBe('/system/tenant');
  });

  it('keeps unknown paths on the final catch-all route', async () => {
    setNavigationLoader(loadDemoNavigation);

    await router.push('/not-a-real-page');

    expect(router.currentRoute.value.name).toBe('RouteNotFound');
  });
});
