import { flushPromises, mount } from '@vue/test-utils';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { getMenuTree } from '@/api/menu';
import { getPackageOptions } from '@/api/package';
import { bindTenantPackage, getTenantPackageConfig, previewTenantPackage } from '@/api/tenant';
import LxSelect from '@/components/ui/LxSelect.vue';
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

const unbound = {
  tenantId: '9401',
  sourcePackageId: null,
  sessionVersion: '2',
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
};
const plan = {
  ...unbound,
  packageId: '501',
  packageName: '用户版',
  packageResourceIds: ['1200', '1201'],
  addedResources: ['1200', '1201'],
  addedCount: 2,
  effectivePoolCount: 2,
  sessionInvalidated: true,
};
function button(text: string) {
  return Array.from(document.body.querySelectorAll<HTMLButtonElement>('button')).find(
    (b) => b.textContent?.trim() === text,
  )!;
}
async function openPackage() {
  const view = mount(TenantPackageDialog, {
    attachTo: document.body,
    props: { open: false, tenant },
  });
  await view.setProps({ open: true });
  await flushPromises();
  return view;
}

describe('TenantPackageDialog', () => {
  beforeEach(() => {
    document.body.innerHTML = '';
    vi.resetAllMocks();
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
      sourcePackageId: null,
      sessionVersion: '2',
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
      sessionVersion: '2',
      sourcePackageId: null,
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
    expect(submit.disabled).toBe(true);
    vi.mocked(previewTenantPackage).mockResolvedValueOnce(plan);
    vi.mocked(bindTenantPackage).mockResolvedValueOnce(plan);
    wrapper.getComponent(LxSelect).vm.$emit('update:modelValue', '501');
    await flushPromises();
    expect(submit.disabled).toBe(false);
    submit.click();
    await flushPromises();

    expect(bindTenantPackage).toHaveBeenCalledWith('9401', '501', plan);
    wrapper.unmount();
  });

  it('配置读取失败时禁止保存，重试成功后仍然需要实际选择', async () => {
    vi.mocked(getTenantPackageConfig).mockRejectedValueOnce(new Error('获取失败'));
    const view = await openPackage();
    expect(button('提交').disabled).toBe(true);
    button('重试').click();
    await flushPromises();
    expect(vi.mocked(getTenantPackageConfig)).toHaveBeenCalledTimes(2);
    expect(button('提交').disabled).toBe(true);
    expect(bindTenantPackage).not.toHaveBeenCalled();
    view.unmount();
  });

  it('预览延迟、读取失败或返回其他租户时不展示旧结果也不能写入', async () => {
    const view = await openPackage();
    let fail!: (reason: Error) => void;
    vi.mocked(previewTenantPackage).mockReturnValueOnce(
      new Promise((_, reject) => {
        fail = reject;
      }),
    );
    view.getComponent(LxSelect).vm.$emit('update:modelValue', '501');
    await flushPromises();
    expect(button('提交').disabled).toBe(true);
    expect(document.body.textContent).not.toContain('变更后权限池');
    fail(new Error('暂时不可用'));
    await flushPromises();
    expect(button('提交').disabled).toBe(true);
    vi.mocked(previewTenantPackage).mockResolvedValueOnce({ ...plan, tenantId: '12' });
    button('重试预览').click();
    await flushPromises();
    expect(button('提交').disabled).toBe(true);
    vi.mocked(previewTenantPackage).mockResolvedValueOnce(plan);
    button('重试预览').click();
    await flushPromises();
    expect(button('提交').disabled).toBe(false);
    expect(bindTenantPackage).not.toHaveBeenCalled();
    view.unmount();
  });

  it('清空产品包先核对移除影响，切换产品包撤销确认', async () => {
    vi.mocked(getTenantPackageConfig).mockResolvedValueOnce({
      tenantId: '9401',
      tenantCode: 'pkg-tenant-a',
      tenantName: '租户A',
      tenantType: 'ENTERPRISE',
      packageId: '501',
      packageName: '用户版',
      packageResourceIds: ['1200'],
      manualResourceIds: [],
      effectiveResourceIds: ['1200'],
    });
    const current = {
      ...plan,
      packageResourceIds: ['1200'],
      effectivePoolCount: 1,
      sourcePackageId: '501',
      sessionInvalidated: false,
      addedResources: [],
      addedCount: 0,
    };
    const cleared = {
      ...unbound,
      sourcePackageId: '501',
      removedResources: ['1200'],
      removedCount: 1,
      sessionInvalidated: true,
    };
    vi.mocked(previewTenantPackage).mockImplementation(async (_, id) => (id ? current : cleared));
    const view = await openPackage();
    expect(previewTenantPackage).toHaveBeenCalledTimes(1);
    button('清空').click();
    await flushPromises();
    expect(button('提交').disabled).toBe(true);
    document.body.querySelector<HTMLInputElement>('[aria-label="确认回收权限"]')!.click();
    await flushPromises();
    expect(button('提交').disabled).toBe(false);
    view.getComponent(LxSelect).vm.$emit('update:modelValue', '501');
    await flushPromises();
    button('清空').click();
    await flushPromises();
    expect(button('提交').disabled).toBe(true);
    view.unmount();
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
      sourcePackageId: '501',
      sessionVersion: '2',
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
