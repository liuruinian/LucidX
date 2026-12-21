import { createPinia, setActivePinia } from 'pinia';
import { beforeEach, describe, expect, it } from 'vitest';
import type { NavNode } from '@/types/navigation';
import { useMenuStore } from './menu';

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
      },
    ],
  },
];

describe('menu store', () => {
  beforeEach(() => {
    window.sessionStorage.clear();
    setActivePinia(createPinia());
  });

  it('persists the navigation tree and loaded flag', () => {
    const menu = useMenuStore();

    menu.set(navTree);

    expect(menu.loaded).toBe(true);
    expect(menu.navTree).toEqual(navTree);
    expect(window.sessionStorage.getItem('lucidx-menu-cache')).toContain('system:tenant');
  });

  it('restores the cached tree in a fresh store instance', () => {
    window.sessionStorage.setItem('lucidx-menu-cache', JSON.stringify({ navTree, loaded: true }));
    setActivePinia(createPinia());
    const menu = useMenuStore();

    expect(menu.loaded).toBe(true);
    expect(menu.navTree).toEqual(navTree);
  });
});
