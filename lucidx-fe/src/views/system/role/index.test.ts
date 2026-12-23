import { createPinia } from 'pinia';
import { enableAutoUnmount, flushPromises, mount } from '@vue/test-utils';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import {
  assignRoleResources,
  getRole,
  getRoleGrantView,
  getRolePage,
  previewRoleResources,
  updateRole,
  deleteRole,
} from '@/api/role';
import type { RoleDiff, RoleGrantView } from '@/types/system';
import { getMenuTree } from '@/api/menu';
import { vPerm } from '@/directives/permission';
import { useAuthStore } from '@/stores/auth';
import RoleView from './index.vue';

vi.mock('@/api/role', () => ({
  assignRoleResources: vi.fn(),
  createRole: vi.fn(),
  deleteRole: vi.fn(),
  getRole: vi.fn(),
  getRoleGrantView: vi.fn(),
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

enableAutoUnmount(afterEach);

function btn(label: string, parent: ParentNode = document.body) {
  return [...parent.querySelectorAll<HTMLButtonElement>('button')].find(
    (b) => b.textContent?.trim() === label,
  );
}

async function render(overview = false) {
  const pinia = createPinia();
  useAuthStore(pinia).profile = {
    userId: '1',
    username: 'admin',
    tenantId: overview ? '1' : '2',
    tenantCode: overview ? 'platform' : 'fixture',
    isolation: 'ROW',
    permissions: ['*'],
    roles: overview ? ['ROLE_ADMIN'] : ['TENANT_ADMIN'],
    sessionVersion: 0,
  };
  const wrapper = mount(RoleView, {
    attachTo: document.body,
    global: { plugins: [pinia], directives: { perm: vPerm } },
  });
  await flushPromises();
  return wrapper;
}

const checkbox = (id: string) =>
  document.querySelector<HTMLInputElement>('.resource-tree [aria-label*="（' + id + '）"]')!;
const dialog = () => document.querySelector<HTMLElement>('[role="dialog"]')!;
let grantView: RoleGrantView;

describe('RoleView resource assignment', () => {
  beforeEach(() => {
    document.body.innerHTML = '';
    window.localStorage.clear();
    window.sessionStorage.clear();
    vi.resetAllMocks();
    vi.mocked(getRolePage).mockResolvedValue({
      records: [
        {
          id: '10',
          roleCode: 'ROLE_OPS',
          roleName: '运维',
          tenantCode: 'fixture',
          tenantName: '测试企业',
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
    const tree: RoleGrantView['tree'] = [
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
    ];
    vi.mocked(getMenuTree).mockResolvedValue(tree);
    grantView = {
      roleId: '10',
      readOnly: false,
      resourceIds: [],
      selectableIds: ['1', '2', '3'],
      tree,
    };
    vi.mocked(getRoleGrantView).mockResolvedValue(grantView);
    vi.mocked(previewRoleResources).mockResolvedValue({ added: ['2'], removed: [], total: 1 });
    vi.mocked(assignRoleResources).mockResolvedValue(1);
  });

  it('selects a resource node and saves the assignment', async () => {
    const wrapper = await render();

    const assignButton = wrapper.findAll('button').find((button) => button.text() === '资源授权');
    await assignButton?.trigger('click');
    await flushPromises();

    const checkbox = document.body.querySelectorAll(
      '.resource-tree input[type="checkbox"]',
    )[1] as HTMLInputElement;
    checkbox.click();
    await flushPromises();
    expect(
      document.body.querySelector<HTMLInputElement>('.resource-tree input')?.indeterminate,
    ).toBe(true);
    expect(btn('保存授权')?.disabled).toBe(true);
    btn('预览差集')!.click();
    await flushPromises();

    const saveButton = [...document.body.querySelectorAll('button')].find(
      (button) => button.textContent?.trim() === '保存授权',
    ) as HTMLButtonElement;
    saveButton.click();
    await flushPromises();

    expect(assignRoleResources).toHaveBeenCalledWith('10', ['2'], []);
    expect(getMenuTree).not.toHaveBeenCalled();
  });

  it('shows the tenant in platform overview and never exposes write actions', async () => {
    vi.mocked(getRoleGrantView).mockResolvedValue({
      ...grantView,
      readOnly: true,
      selectableIds: [],
      resourceIds: ['2'],
    });
    const wrapper = await render(true);
    expect(wrapper.text()).toContain('只读');
    expect(wrapper.text()).toContain('测试企业');
    for (const name of ['新建角色', '编辑', '删除', '资源授权']) expect(btn(name)).toBeUndefined();
    btn('查看授权')!.click();
    await flushPromises();
    expect(checkbox('system:tenant').checked).toBe(true);
    expect(checkbox('system:tenant').disabled).toBe(true);
    expect(btn('保存授权')).toBeUndefined();
    expect(previewRoleResources).not.toHaveBeenCalled();
  });

  it('does not allow saving a failed load, and retry restores the original selection', async () => {
    vi.mocked(getRoleGrantView)
      .mockRejectedValueOnce(new Error('读取失败'))
      .mockResolvedValueOnce({ ...grantView, resourceIds: ['2'] });
    await render();
    btn('资源授权')!.click();
    await flushPromises();
    expect(dialog().textContent).toContain('读取失败');
    expect(btn('保存授权')!.disabled).toBe(true);
    btn('重试', dialog())!.click();
    await flushPromises();
    expect(checkbox('system:tenant').checked).toBe(true);
    expect(btn('保存授权')!.disabled).toBe(true);
    expect(assignRoleResources).not.toHaveBeenCalled();
  });

  it('discards an older preview as soon as selection changes and blocks a failed preview', async () => {
    let finish!: (value: RoleDiff) => void;
    vi.mocked(previewRoleResources)
      .mockReturnValueOnce(
        new Promise((resolve) => {
          finish = resolve;
        }),
      )
      .mockRejectedValueOnce(new Error('差异读取失败'));
    await render();
    btn('资源授权')!.click();
    await flushPromises();
    checkbox('system:tenant').click();
    await flushPromises();
    btn('预览差集')!.click();
    await flushPromises();
    checkbox('system:role:list').click();
    await flushPromises();
    finish({ added: ['2'], removed: [], total: 1 });
    await flushPromises();
    expect(dialog().textContent).not.toContain('新增 1 项');
    expect(btn('保存授权')!.disabled).toBe(true);
    btn('预览差集')!.click();
    await flushPromises();
    expect(dialog().textContent).toContain('差异读取失败');
    expect(btn('保存授权')!.disabled).toBe(true);
  });

  it('refuses to submit if the granted target differs from the server preview', async () => {
    vi.mocked(previewRoleResources).mockResolvedValue({ added: ['3'], removed: [], total: 1 });
    await render();
    btn('资源授权')!.click();
    await flushPromises();
    checkbox('system:tenant').click();
    await flushPromises();
    btn('预览差集')!.click();
    await flushPromises();
    expect(dialog().textContent).toContain('预览与勾选不一致');
    expect(btn('保存授权')!.disabled).toBe(true);
    expect(assignRoleResources).not.toHaveBeenCalled();
  });

  it('searches without clearing other grants and cannot bulk grant filtered-out items', async () => {
    vi.mocked(getRoleGrantView).mockResolvedValue({ ...grantView, resourceIds: ['3'] });
    vi.mocked(previewRoleResources).mockResolvedValue({ added: ['2'], removed: [], total: 2 });
    await render();
    btn('资源授权')!.click();
    await flushPromises();
    const search = dialog().querySelector<HTMLInputElement>('[aria-label="搜索授权资源"]')!;
    search.value = '租户管理';
    search.dispatchEvent(new Event('input', { bubbles: true }));
    await flushPromises();
    expect(checkbox('system:role:list')).toBeNull();
    expect(btn('全选')).toBeUndefined();
    checkbox('system:tenant').click();
    await flushPromises();
    btn('预览差集')!.click();
    await flushPromises();
    expect(previewRoleResources).toHaveBeenCalledWith('10', ['2', '3'], ['3']);
    expect(btn('保存授权')!.disabled).toBe(false);
  });

  it('requires an explicit acknowledgement for removals including clearing a role', async () => {
    vi.mocked(getRoleGrantView).mockResolvedValue({ ...grantView, resourceIds: ['2'] });
    vi.mocked(previewRoleResources).mockResolvedValue({ added: [], removed: ['2'], total: 0 });
    await render();
    btn('资源授权')!.click();
    await flushPromises();
    checkbox('system:tenant').click();
    await flushPromises();
    btn('预览差集')!.click();
    await flushPromises();
    expect(btn('保存授权')!.disabled).toBe(true);
    dialog().querySelector<HTMLInputElement>('input[aria-label="确认移除授权"]')!.click();
    await flushPromises();
    btn('保存授权')!.click();
    await flushPromises();
    expect(assignRoleResources).toHaveBeenCalledWith('10', [], ['2']);
  });

  it('exposes remaining grants sharing the same permission and previews the extra removal', async () => {
    const menu = grantView.tree[0].children![0];
    menu.perms = 'system:tenant:list';
    menu.children = [
      {
        ...menu,
        id: '4',
        resourceType: 'API',
        resourceName: '租户分页',
        resourceCode: 'tenant:api:page',
        parentId: '2',
      },
    ];
    vi.mocked(getRoleGrantView).mockResolvedValue({
      ...grantView,
      selectableIds: ['1', '2', '3', '4'],
      resourceIds: ['2', '4'],
    });
    vi.mocked(previewRoleResources)
      .mockResolvedValueOnce({ added: [], removed: ['4'], total: 1 })
      .mockResolvedValueOnce({ added: [], removed: ['2', '4'], total: 0 });
    await render();
    btn('资源授权')!.click();
    await flushPromises();
    checkbox('tenant:api:page').click();
    await flushPromises();
    btn('预览差集')!.click();
    await flushPromises();
    expect(dialog().textContent).toContain('同一权限标识');
    expect(dialog().textContent).toContain('system:tenant:list');
    dialog().querySelector<HTMLInputElement>('input[aria-label="确认移除授权"]')!.click();
    await flushPromises();
    dialog().querySelector<HTMLButtonElement>('.shared-grants button')!.click();
    await flushPromises();
    expect(btn('保存授权')!.disabled).toBe(true);
    btn('预览差集')!.click();
    await flushPromises();
    expect(dialog().textContent).toContain('移除 2 项');
    expect(btn('保存授权')!.disabled).toBe(true);
    expect(assignRoleResources).not.toHaveBeenCalled();
  });

  it('discards a late grant response after another dialog is opened', async () => {
    let finish!: (value: RoleGrantView) => void;
    vi.mocked(getRoleGrantView)
      .mockReturnValueOnce(
        new Promise((resolve) => {
          finish = resolve;
        }),
      )
      .mockResolvedValueOnce({ ...grantView, resourceIds: ['3'] });
    await render();
    btn('资源授权')!.click();
    await flushPromises();
    btn('取消', dialog())!.click();
    await flushPromises();
    btn('资源授权')!.click();
    await flushPromises();
    finish({ ...grantView, resourceIds: ['2'] });
    await flushPromises();
    expect(checkbox('system:role:list').checked).toBe(true);
    expect(checkbox('system:tenant').checked).toBe(false);
  });

  it('keeps update disabled until a successful role detail retry', async () => {
    vi.mocked(getRole).mockRejectedValueOnce(new Error('详情加载失败'));
    await render();
    btn('编辑')!.click();
    await flushPromises();
    expect(btn('保存')!.disabled).toBe(true);
    btn('重试', dialog())!.click();
    await flushPromises();
    expect(btn('保存')!.disabled).toBe(false);
    expect(updateRole).not.toHaveBeenCalled();
  });

  it('confirms deletion in the dialog and respects cancel', async () => {
    await render();
    btn('删除')!.click();
    await flushPromises();
    expect(dialog().textContent).toContain('ROLE_OPS');
    btn('取消', dialog())!.click();
    await flushPromises();
    expect(deleteRole).not.toHaveBeenCalled();
  });
});
