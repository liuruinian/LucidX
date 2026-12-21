import { createPinia } from 'pinia';
import { flushPromises, mount } from '@vue/test-utils';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { assignRoleResources, getRole, getRolePage, previewRoleResources } from '@/api/role';
import { getMenuTree } from '@/api/menu';
import { vPerm } from '@/directives/permission';
import { useAuthStore } from '@/stores/auth';
import RoleView from './index.vue';

vi.mock('@/api/role', () => ({
  assignRoleResources: vi.fn(),
  createRole: vi.fn(),
  deleteRole: vi.fn(),
  getRole: vi.fn(),
  getRolePage: vi.fn(),
  previewRoleResources: vi.fn(),
  updateRole: vi.fn(),
}));
vi.mock('@/api/menu', () => ({
  getMenuTree: vi.fn(),
  getNavigation: vi.fn(),
  createMenu: vi.fn(),
  updateMenu: vi.fn(),
  deleteMenu: vi.fn(),
}));

describe('RoleView resource assignment', () => {
  beforeEach(() => {
    window.localStorage.clear();
    window.sessionStorage.clear();
    vi.clearAllMocks();
    vi.mocked(getRolePage).mockResolvedValue({
      records: [
        {
          id: '10',
          roleCode: 'ROLE_OPS',
          roleName: '运维',
          dataScope: 'SELF',
          protectedRole: false,
          status: 'ACTIVE',
        },
      ],
      total: '1',
      pageNum: 1,
      pageSize: 10,
    });
    vi.mocked(getRole).mockResolvedValue({
      id: '10',
      roleCode: 'ROLE_OPS',
      roleName: '运维',
      dataScope: 'SELF',
      protectedRole: false,
      status: 'ACTIVE',
      resourceIds: [],
    });
    vi.mocked(getMenuTree).mockResolvedValue([
      {
        id: '1',
        resourceType: 'DIR',
        scope: 'T',
        resourceCode: 'system',
        resourceName: '系统管理',
        status: 'ACTIVE',
        children: [
          {
            id: '2',
            parentId: '1',
            resourceType: 'MENU',
            scope: 'T',
            resourceCode: 'system:tenant',
            resourceName: '租户管理',
            status: 'ACTIVE',
          },
          {
            id: '3',
            parentId: '1',
            resourceType: 'MENU',
            scope: 'T',
            resourceCode: 'system:role:list',
            resourceName: '角色管理',
            status: 'ACTIVE',
          },
        ],
      },
    ]);
    vi.mocked(previewRoleResources).mockResolvedValue({ added: ['2'], removed: [], total: 1 });
    vi.mocked(assignRoleResources).mockResolvedValue(1);
  });

  it('selects a resource node and saves the assignment', async () => {
    const pinia = createPinia();
    const auth = useAuthStore(pinia);
    auth.profile = {
      userId: '1',
      username: 'admin',
      tenantId: '1',
      tenantCode: 'platform',
      isolation: 'ROW',
      permissions: ['*'],
      roles: ['ROLE_ADMIN'],
      sessionVersion: 0,
    };

    const wrapper = mount(RoleView, {
      attachTo: document.body,
      global: { plugins: [pinia], directives: { perm: vPerm } },
    });
    await flushPromises();

    const assignButton = wrapper.findAll('button').find((button) => button.text() === '资源授权');
    await assignButton?.trigger('click');
    await flushPromises();

    const checkbox = document.body.querySelectorAll(
      '.resource-tree input[type="checkbox"]',
    )[1] as HTMLInputElement;
    checkbox.click();
    await flushPromises();

    const saveButton = [...document.body.querySelectorAll('button')].find(
      (button) => button.textContent?.trim() === '保存授权',
    ) as HTMLButtonElement;
    saveButton.click();
    await flushPromises();

    expect(assignRoleResources).toHaveBeenCalledWith('10', ['2']);
    wrapper.unmount();
  });
});
