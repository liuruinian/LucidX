import { flushPromises, mount } from '@vue/test-utils';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { getMenuTree } from '@/api/menu';
import { getPackageOptions } from '@/api/package';
import { bindTenantPackage, getTenantPackageConfig, previewTenantPackage } from '@/api/tenant';
import type { Resource, Tenant } from '@/types/system';
import TenantPackageDialog from './TenantPackageDialog.vue';

vi.mock('@/api/tenant', () => ({
  bindTenantPackage: vi.fn(),
  getTenantPackageConfig: vi.fn(),
  previewTenantPackage: vi.fn(),
}));
vi.mock('@/api/package', () => ({
  getPackageOptions: vi.fn(),
}));
vi.mock('@/api/menu', () => ({
  getMenuTree: vi.fn(),
}));

const tenant: Tenant = {
  id: '9401',
  tenantCode: 'pkg-tenant-a',
  tenantName: '租户A',
  tenantType: 'ENTERPRISE',
  isolationMode: 'ROW',
  status: 'ACTIVE',
  sessionVersion: '0',
};

const tree: Resource[] = [
  {
    id: '1000',
    parentId: '0',
    resourceType: 'DIR',
    scope: 'T',
    resourceCode: 'system',
    resourceName: '系统管理',
    status: 'ACTIVE',
    children: [
      {
        id: '1200',
        parentId: '1000',
        resourceType: 'MENU',
        scope: 'T',
        resourceCode: 'system:user:list',
        resourceName: '用户管理',
        status: 'ACTIVE',
        children: [
          {
            id: '1201',
            parentId: '1200',
            resourceType: 'BUTTON',
            scope: 'T',
            resourceCode: 'system:user:create',
            resourceName: '新建用户',
            status: 'ACTIVE',
          },
        ],
      },
    ],
  },
];

describe('TenantPackageDialog', () => {
  beforeEach(() => {
    document.body.innerHTML = '';
    vi.clearAllMocks();
    vi.mocked(getTenantPackageConfig).mockResolvedValue({
      tenantId: '9401',
      tenantCode: 'pkg-tenant-a',
      tenantName: '租户A',
      tenantType: 'ENTERPRISE',
      packageId: null,
      packageName: null,
      packageResourceIds: [],
      manualResourceIds: [],
      effectiveResourceIds: [],
    });
    vi.mocked(getPackageOptions).mockResolvedValue([
      { id: '501', packageCode: 'user_plan', packageName: '用户版' },
    ]);
    vi.mocked(getMenuTree).mockResolvedValue(tree);
    vi.mocked(previewTenantPackage).mockResolvedValue({
      tenantId: '9401',
      packageId: null,
      packageName: null,
      packageResourceIds: [],
      addedResources: [],
      removedResources: [],
      addedCount: 0,
      removedCount: 0,
      effectivePoolCount: 0,
      roleGrantsToRevoke: '0',
      rolesAffected: '0',
      sessionInvalidated: false,
    });
    vi.mocked(bindTenantPackage).mockResolvedValue({
      tenantId: '9401',
      packageId: null,
      packageName: null,
      packageResourceIds: [],
      addedResources: [],
      removedResources: [],
      addedCount: 0,
      removedCount: 0,
      effectivePoolCount: 0,
      roleGrantsToRevoke: '0',
      rolesAffected: '0',
      sessionInvalidated: false,
    });
  });

  it('loads config, renders preview and submits binding', async () => {
    const wrapper = mount(TenantPackageDialog, {
      attachTo: document.body,
      props: { open: false, tenant },
    });

    await wrapper.setProps({ open: true });
    await flushPromises();

    expect(getTenantPackageConfig).toHaveBeenCalledWith('9401');
    expect(previewTenantPackage).toHaveBeenCalledWith('9401', null);
    expect(document.body.textContent).toContain('影响预览');
    expect(document.body.textContent).toContain('未选择产品包');

    const submit = [...document.body.querySelectorAll('button')].find(
      (button) => button.textContent?.trim() === '提交',
    ) as HTMLButtonElement;
    submit.click();
    await flushPromises();

    expect(bindTenantPackage).toHaveBeenCalledWith('9401', null);
    wrapper.unmount();
  });

  it('collapses preview menus by default and supports expand/collapse all', async () => {
    vi.mocked(getTenantPackageConfig).mockResolvedValue({
      tenantId: '9401',
      tenantCode: 'pkg-tenant-a',
      tenantName: '租户A',
      tenantType: 'ENTERPRISE',
      packageId: '501',
      packageName: '用户版',
      packageResourceIds: ['1200', '1201'],
      manualResourceIds: [],
      effectiveResourceIds: ['1200', '1201'],
    });
    vi.mocked(previewTenantPackage).mockResolvedValue({
      tenantId: '9401',
      packageId: '501',
      packageName: '用户版',
      packageResourceIds: ['1200', '1201'],
      addedResources: ['1200', '1201'],
      removedResources: [],
      addedCount: 2,
      removedCount: 0,
      effectivePoolCount: 2,
      roleGrantsToRevoke: '0',
      rolesAffected: '0',
      sessionInvalidated: true,
    });
    const wrapper = mount(TenantPackageDialog, {
      attachTo: document.body,
      props: { open: false, tenant },
    });

    await wrapper.setProps({ open: true });
    await flushPromises();

    expect(document.body.textContent).toContain('用户管理');
    expect(document.body.textContent).not.toContain('新建用户');

    const expandAllButton = [...document.body.querySelectorAll('button')].find(
      (button) => button.textContent?.trim() === '展开全部',
    ) as HTMLButtonElement;
    expandAllButton.click();
    await flushPromises();
    expect(document.body.textContent).toContain('新建用户');

    const collapseAllButton = [...document.body.querySelectorAll('button')].find(
      (button) => button.textContent?.trim() === '收起全部',
    ) as HTMLButtonElement;
    collapseAllButton.click();
    await flushPromises();
    expect(document.body.textContent).not.toContain('用户管理');
    wrapper.unmount();
  });
});
