import { createPinia } from 'pinia';
import { flushPromises, mount } from '@vue/test-utils';
import { createMemoryHistory, createRouter } from 'vue-router';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { getMenuTree } from '@/api/menu';
import { getRolePage } from '@/api/role';
import { getTenantPage } from '@/api/tenant';
import { getUserPage } from '@/api/user';
import { useAuthStore } from '@/stores/auth';
import { useMenuStore } from '@/stores/menu';
import { useWorkspaceStore } from '@/stores/workspace';
import WorkspaceView from './WorkspaceView.vue';

vi.mock('@/api/menu', () => ({ getMenuTree: vi.fn() }));
vi.mock('@/api/role', () => ({ getRolePage: vi.fn() }));
vi.mock('@/api/tenant', () => ({ getTenantPage: vi.fn() }));
vi.mock('@/api/user', () => ({ getUserPage: vi.fn() }));

const navTree = [
  {
    id: '1',
    resourceType: 'DIR' as const,
    resourceCode: 'system',
    resourceName: '系统管理',
    children: [
      {
        id: '2',
        parentId: '1',
        resourceType: 'MENU' as const,
        resourceCode: 'system:user:list',
        resourceName: '用户管理',
        routePath: '/system/user',
      },
      {
        id: '3',
        parentId: '1',
        resourceType: 'MENU' as const,
        resourceCode: 'system:role:list',
        resourceName: '角色管理',
        routePath: '/system/role',
      },
    ],
  },
];

async function render(platform = false) {
  const pinia = createPinia();
  useAuthStore(pinia).profile = {
    userId: '1',
    username: 'admin',
    tenantId: platform ? '1' : '2',
    tenantCode: platform ? 'platform' : 'fixture',
    isolation: 'ROW',
    permissions: ['system:tenant:list', 'system:user:list', 'system:role:list', 'system:menu:list'],
    roles: ['TENANT_ADMIN'],
    sessionVersion: 0,
  };
  useMenuStore(pinia).set(navTree);
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/workspace', name: 'workspace', component: WorkspaceView },
      { path: '/system/user', name: 'system:user:list', component: { template: '<div />' } },
      { path: '/system/role', name: 'system:role:list', component: { template: '<div />' } },
    ],
  });
  await router.push('/workspace');
  await router.isReady();
  const wrapper = mount(WorkspaceView, { global: { plugins: [pinia, router] } });
  await flushPromises();
  return { wrapper, pinia };
}

describe('WorkspaceView', () => {
  beforeEach(() => {
    vi.resetAllMocks();
    window.localStorage.clear();
    vi.mocked(getTenantPage).mockResolvedValue({
      records: [],
      total: '2',
      pageNum: 1,
      pageSize: 1,
    });
    vi.mocked(getUserPage).mockResolvedValue({ records: [], total: '3', pageNum: 1, pageSize: 1 });
    vi.mocked(getRolePage).mockResolvedValue({
      records: [
        {
          id: '9',
          roleCode: 'TENANT_ADMIN',
          roleName: '租户管理员',
          dataScope: 'ALL',
          protectedRole: true,
          status: 'ACTIVE',
        },
      ],
      total: '1',
      pageNum: 1,
      pageSize: 200,
    });
    vi.mocked(getMenuTree).mockResolvedValue([]);
  });

  it('labels tenant metrics as current tenant and platform metrics as platform scope', async () => {
    const tenant = await render(false);
    expect(tenant.wrapper.text()).toContain('当前租户');
    expect(tenant.wrapper.text()).toContain('平台范围');
    tenant.wrapper.unmount();

    const platform = await render(true);
    expect(platform.wrapper.text()).toContain('平台范围');
    platform.wrapper.unmount();
  });

  it('prefers human-readable role names and keeps the code secondary', async () => {
    const { wrapper } = await render(false);

    expect(wrapper.text()).toContain('租户管理员');
    expect(wrapper.text()).toContain('TENANT_ADMIN');
    expect(wrapper.text()).not.toContain('TENANT_ADMIN、');
  });

  it('orders pinned, recent and default shortcuts and supports pinning', async () => {
    const { wrapper, pinia } = await render(false);
    const shortcuts = useWorkspaceStore(pinia);
    shortcuts.recordVisit('system:role:list');
    shortcuts.togglePin('system:user:list');
    await flushPromises();

    const links = wrapper.findAll('.quick-link__main');
    expect(links[0]?.text()).toContain('用户管理');
    expect(links[1]?.text()).toContain('角色管理');
    const pin = wrapper.get('[aria-label="取消固定用户管理"]');
    expect(pin.attributes('aria-pressed')).toBe('true');
    await pin.trigger('click');
    expect(shortcuts.isPinned('system:user:list')).toBe(false);
  });
});
