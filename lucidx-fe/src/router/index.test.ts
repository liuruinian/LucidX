import { createPinia, setActivePinia } from 'pinia';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { useAuthStore } from '@/stores/auth';
import router, { setNavigationLoader } from './index';
import { loadDemoNavigation } from './demoNavigation';

function authenticate() {
  const header = btoa(JSON.stringify({ alg: 'RS256', typ: 'JWT' }));
  const payload = btoa(
    JSON.stringify({
      sub: '10001',
      tenant_id: '1',
      tenant_code: 'platform',
      isolation: 'ROW',
      permissions: ['system:tenant:list'],
      roles: ['ROLE_ADMIN'],
      tsv: 0,
      exp: Math.floor(Date.now() / 1000) + 3600,
    }),
  );
  const auth = useAuthStore();
  auth.accessToken = `${header}.${payload}.signature`;
  auth.refreshToken = 'refresh-token';
}

describe('router navigation guard', () => {
  beforeEach(() => {
    window.localStorage.clear();
    window.sessionStorage.clear();
    window.scrollTo = vi.fn();
    setActivePinia(createPinia());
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
    useAuthStore().clearSession();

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
