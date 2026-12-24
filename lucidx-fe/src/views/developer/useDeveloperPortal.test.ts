import { beforeEach, describe, expect, it, vi } from 'vitest';
import { getDeveloperProfile, getDeveloperRoutes, verifyDeveloperRoute } from '@/api/developer';
import { useDeveloperPortal } from './useDeveloperPortal';

vi.mock('@/api/developer', () => ({
  getDeveloperProfile: vi.fn(),
  getDeveloperRoutes: vi.fn(),
  verifyDeveloperRoute: vi.fn(),
}));

const demoSecret = ['sk', 'demo'].join('_');

describe('useDeveloperPortal', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    window.localStorage.clear();
    vi.mocked(getDeveloperProfile).mockResolvedValue({
      tenantId: '1',
      tenantCode: 'tenant-a',
      appKey: 'ak_demo',
      customerCode: 'C001',
      customerName: 'Demo',
      userId: '2',
      username: 'alice',
      nickname: 'Alice',
      status: 1,
      syncStatus: 'SYNCED',
    });
    vi.mocked(getDeveloperRoutes).mockResolvedValue([
      {
        routeKey: 'demo_items',
        routeName: 'Demo Items',
        module: 'demo',
        httpMethod: 'GET',
        uri: '/demo/items',
        aclEnabled: true,
        status: 'ACTIVE',
        syncStatus: 'SYNCED',
      },
    ]);
  });

  it('keeps credentials in memory only and loads the scoped profile and routes', async () => {
    const storage = vi.spyOn(Storage.prototype, 'setItem');
    const portal = useDeveloperPortal();
    portal.appKey.value = 'ak_demo';
    portal.secret.value = demoSecret;

    await portal.connect();

    expect(getDeveloperProfile).toHaveBeenCalledWith({ appKey: 'ak_demo', secret: demoSecret });
    expect(getDeveloperRoutes).toHaveBeenCalledWith({ appKey: 'ak_demo', secret: demoSecret });
    expect(portal.profile.value?.appKey).toBe('ak_demo');
    expect(portal.routes.value).toHaveLength(1);
    expect(storage).not.toHaveBeenCalled();
  });

  it('verifies an authorized route and clears all identity state on disconnect', async () => {
    vi.mocked(verifyDeveloperRoute).mockResolvedValue({
      routeKey: 'demo_items',
      status: 200,
      elapsedMs: 12,
      headers: {},
      body: '{"ok":true}',
      curl: 'curl demo',
    });
    const portal = useDeveloperPortal();
    portal.appKey.value = 'ak_demo';
    portal.secret.value = demoSecret;
    await portal.connect();

    await portal.verify(portal.routes.value[0]!);

    expect(verifyDeveloperRoute).toHaveBeenCalledWith(
      { appKey: 'ak_demo', secret: demoSecret },
      { method: 'GET', path: '/demo/items' },
    );
    expect(portal.verification.value?.status).toBe(200);
    portal.disconnect();
    expect(portal.secret.value).toBe('');
    expect(portal.profile.value).toBeNull();
    expect(portal.routes.value).toEqual([]);
    expect(portal.verification.value).toBeNull();
  });

  it('surfaces authentication failures without persisting the secret', async () => {
    vi.mocked(getDeveloperProfile).mockRejectedValue(new Error('API-Key 认证失败'));
    const portal = useDeveloperPortal();
    portal.appKey.value = 'ak_demo';
    portal.secret.value = demoSecret;

    await portal.connect();

    expect(portal.error.value).toBe('API-Key 认证失败');
    expect(portal.secret.value).toBe('');
    expect(window.localStorage.length).toBe(0);
  });
});
