import { createPinia, setActivePinia } from 'pinia';
import { createMemoryHistory, createRouter, type Router } from 'vue-router';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { useMenuStore } from '@/stores/menu';
import type { NavNode } from '@/types/navigation';
import { ensureDynamicRoutes, registerDynamicRoutes, resetDynamicRoutes } from './dynamicRoutes';

const navTree: NavNode[] = [
  {
    id: '1',
    resourceType: 'DIR',
    resourceCode: 'system',
    resourceName: '系统管理',
    children: [
      {
        id: '2',
        parentId: '1',
        resourceType: 'MENU',
        resourceCode: 'system:tenant',
        resourceName: '租户管理',
        routePath: '/system/tenant',
        component: 'system/tenant/index',
      },
      {
        id: '3',
        parentId: '1',
        resourceType: 'MENU',
        resourceCode: 'system:user',
        resourceName: '用户管理',
        routePath: 'system/user',
        component: 'system/user/index',
      },
    ],
  },
];

function createTestRouter(): Router {
  return createRouter({
    history: createMemoryHistory(),
    routes: [
      {
        path: '/',
        name: 'BasicLayout',
        component: { template: '<RouterView />' },
        children: [
          {
            path: 'workspace',
            name: 'workspace',
            component: { template: '<div>workspace</div>' },
          },
        ],
      },
      {
        path: '/:pathMatch(.*)*',
        name: 'RouteNotFound',
        component: { template: '<div>404</div>' },
      },
    ],
  });
}

describe('dynamic routes', () => {
  beforeEach(() => {
    window.sessionStorage.clear();
    setActivePinia(createPinia());
  });

  it('registers menu routes before the catch-all and normalizes paths', () => {
    const router = createTestRouter();

    const names = registerDynamicRoutes(router, navTree);

    expect(names).toEqual(['system:tenant', 'system:user']);
    expect(router.resolve('/system/tenant').name).toBe('system:tenant');
    expect(router.resolve('/system/user').name).toBe('system:user');
    expect(router.resolve('/system/tenant').matched.map((record) => record.name)).toContain(
      'BasicLayout',
    );
  });

  it('removes dynamic routes on reset', () => {
    const router = createTestRouter();
    registerDynamicRoutes(router, navTree);

    resetDynamicRoutes(router);

    expect(router.resolve('/system/tenant').name).toBe('RouteNotFound');
  });

  it('loads navigation once when the cache is missing', async () => {
    const router = createTestRouter();
    const menu = useMenuStore();
    const loader = vi.fn(async () => navTree);

    await ensureDynamicRoutes(router, menu, loader);

    expect(loader).toHaveBeenCalledTimes(1);
    expect(menu.loaded).toBe(true);
    expect(menu.registeredRouteNames).toEqual(['system:tenant', 'system:user']);
    expect(router.resolve('/system/tenant').name).toBe('system:tenant');
  });

  it('rebuilds routes from cache on a fresh router without reloading', async () => {
    window.sessionStorage.setItem('lucidx-menu-cache', JSON.stringify({ navTree, loaded: true }));
    setActivePinia(createPinia());
    const router = createTestRouter();
    const menu = useMenuStore();
    const loader = vi.fn(async () => {
      throw new Error('cache hit should not call the loader');
    });

    await ensureDynamicRoutes(router, menu, loader);

    expect(loader).not.toHaveBeenCalled();
    expect(router.resolve('/system/tenant').name).toBe('system:tenant');
    expect(router.resolve('/system/user').name).toBe('system:user');
  });
});
