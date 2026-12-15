import { createPinia } from 'pinia';
import { mount } from '@vue/test-utils';
import { createMemoryHistory, createRouter } from 'vue-router';
import { beforeEach, describe, expect, it } from 'vitest';
import App from '@/App.vue';
import { useMenuStore } from '@/stores/menu';
import type { NavNode } from '@/types/navigation';
import BasicLayout from './BasicLayout.vue';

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

describe('BasicLayout', () => {
  beforeEach(() => {
    window.localStorage.clear();
    window.sessionStorage.clear();
    document.documentElement.removeAttribute('data-theme');
  });

  it('renders the sidebar, active menu item and routed content', async () => {
    const pinia = createPinia();
    const router = createRouter({
      history: createMemoryHistory(),
      routes: [
        {
          path: '/',
          name: 'BasicLayout',
          component: BasicLayout,
          children: [
            {
              path: 'system/tenant',
              name: 'system:tenant',
              component: { template: '<h2>租户页面</h2>' },
              meta: { title: '租户管理', resourceCode: 'system:tenant' },
            },
          ],
        },
      ],
    });
    useMenuStore(pinia).set(navTree);
    await router.push('/system/tenant');
    await router.isReady();

    const wrapper = mount(App, { global: { plugins: [pinia, router] } });
    const activeLink = wrapper.get('.sidebar-menu__link.is-active');

    expect(wrapper.text()).toContain('系统管理');
    expect(activeLink.text()).toContain('租户管理');
    expect(activeLink.attributes('aria-current')).toBe('page');
    expect(wrapper.text()).toContain('租户页面');

    wrapper.unmount();
  });

  it('switches the global theme from the layout topbar', async () => {
    const pinia = createPinia();
    const router = createRouter({
      history: createMemoryHistory(),
      routes: [
        {
          path: '/',
          name: 'BasicLayout',
          component: BasicLayout,
          children: [
            {
              path: 'workspace',
              name: 'workspace',
              component: { template: '<div>workspace</div>' },
            },
          ],
        },
      ],
    });
    await router.push('/');
    await router.isReady();

    const wrapper = mount(App, { global: { plugins: [pinia, router] } });
    await wrapper.get('[data-testid="theme-toggle"]').trigger('click');

    expect(document.documentElement.dataset.theme).toBe('dark');
    expect(wrapper.get('[data-testid="theme-label"]').text()).toBe('深色');

    wrapper.unmount();
  });
});
