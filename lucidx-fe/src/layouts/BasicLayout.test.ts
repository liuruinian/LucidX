import { createPinia } from 'pinia';
import { flushPromises, mount } from '@vue/test-utils';
import { createMemoryHistory, createRouter } from 'vue-router';
import { nextTick } from 'vue';
import { beforeEach, describe, expect, it, vi } from 'vitest';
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
    document.body.style.overflow = '';
    window.matchMedia = vi.fn().mockImplementation((query: string) => ({
      matches: false,
      media: query,
      onchange: null,
      addListener: vi.fn(),
      removeListener: vi.fn(),
      addEventListener: vi.fn(),
      removeEventListener: vi.fn(),
      dispatchEvent: vi.fn(),
    }));
  });

  async function renderLayout() {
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
            {
              path: 'system/tenant',
              name: 'system:tenant',
              component: { template: '<div>tenant</div>' },
              meta: { title: '租户管理', resourceCode: 'system:tenant' },
            },
          ],
        },
      ],
    });
    useMenuStore(pinia).set(navTree);
    await router.push('/');
    await router.isReady();
    const wrapper = mount(App, {
      attachTo: document.body,
      global: { plugins: [pinia, router] },
    });
    return wrapper;
  }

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
    expect(wrapper.get('[data-testid="theme-toggle"]').attributes('aria-pressed')).toBe('false');
    await wrapper.get('[data-testid="theme-toggle"]').trigger('click');

    expect(document.documentElement.dataset.theme).toBe('dark');
    expect(wrapper.get('[data-testid="theme-label"]').text()).toBe('深色');
    expect(wrapper.get('[data-testid="theme-toggle"]').attributes('aria-pressed')).toBe('true');
    expect(wrapper.get('[data-testid="theme-toggle"]').attributes('aria-label')).toBe(
      '切换到浅色主题',
    );

    wrapper.unmount();
  });

  it('keeps the closed mobile drawer inert and hidden from assistive technology', async () => {
    useMobileViewport();
    const wrapper = await renderLayout();

    const sidebar = wrapper.get('.basic-layout__sidebar');
    expect(sidebar.attributes('inert')).toBe('true');
    expect(sidebar.attributes('aria-hidden')).toBe('true');
    expect(wrapper.get('.basic-layout__mobile-workspace').text()).toBe('workspace');

    wrapper.unmount();
  });

  it('moves and traps focus, locks background scrolling and restores focus on Escape', async () => {
    useMobileViewport();
    const wrapper = await renderLayout();
    const opener = wrapper.get('[aria-label="打开导航"]');
    (opener.element as HTMLButtonElement).focus();

    await opener.trigger('click');
    await nextTick();

    const sidebar = wrapper.get('.basic-layout__sidebar');
    const close = wrapper.get('.basic-layout__mobile-close');
    expect(document.activeElement).toBe(close.element);
    expect(sidebar.attributes('inert')).toBeUndefined();
    expect(sidebar.attributes('aria-hidden')).toBeUndefined();
    expect(wrapper.get('.basic-layout__body').attributes('inert')).toBe('true');
    expect(document.body.style.overflow).toBe('hidden');

    const focusable = () =>
      [
        ...sidebar.element.querySelectorAll<HTMLElement>(
          'button:not(:disabled), a[href], input:not(:disabled), select:not(:disabled), textarea:not(:disabled), [tabindex]:not([tabindex="-1"])',
        ),
      ].filter(
        (element) =>
          !element.hasAttribute('hidden') && element.getAttribute('aria-hidden') !== 'true',
      );
    const items = focusable();
    items.at(-1)?.focus();
    sidebar.element.dispatchEvent(
      new KeyboardEvent('keydown', { key: 'Tab', bubbles: true, cancelable: true }),
    );
    expect(document.activeElement).toBe(items[0]);

    items[0]?.focus();
    sidebar.element.dispatchEvent(
      new KeyboardEvent('keydown', { key: 'Tab', shiftKey: true, bubbles: true, cancelable: true }),
    );
    expect(document.activeElement).toBe(items.at(-1));

    window.dispatchEvent(
      new KeyboardEvent('keydown', { key: 'Escape', bubbles: true, cancelable: true }),
    );
    await flushPromises();

    expect(wrapper.get('.basic-layout__sidebar').attributes('inert')).toBe('true');
    expect(wrapper.get('.basic-layout__body').attributes('inert')).toBeUndefined();
    expect(document.body.style.overflow).toBe('');
    expect(document.activeElement).toBe(opener.element);

    wrapper.unmount();
  });

  it('moves focus to the routed content after activating a mobile navigation link', async () => {
    useMobileViewport();
    const wrapper = await renderLayout();
    await wrapper.get('[aria-label="打开导航"]').trigger('click');
    await flushPromises();

    await wrapper.get('.sidebar-menu__link').trigger('click');
    await flushPromises();

    expect(wrapper.get('.basic-layout__sidebar').attributes('inert')).toBe('true');
    expect(document.activeElement).toBe(wrapper.get('main').element);
    wrapper.unmount();
  });
});

function useMobileViewport() {
  window.matchMedia = vi.fn().mockImplementation((query: string) => ({
    matches: query.includes('max-width'),
    media: query,
    onchange: null,
    addListener: vi.fn(),
    removeListener: vi.fn(),
    addEventListener: vi.fn(),
    removeEventListener: vi.fn(),
    dispatchEvent: vi.fn(),
  }));
}
