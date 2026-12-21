import { createPinia } from 'pinia';
import { enableAutoUnmount, flushPromises, mount } from '@vue/test-utils';
import { afterEach, beforeAll, beforeEach, describe, expect, it, vi } from 'vitest';
import { getMenuTree } from '@/api/menu';
import {
  createPackage,
  deletePackage,
  getPackagePage,
  previewPackageImpact,
  updatePackage,
} from '@/api/package';
import { vPerm } from '@/directives/permission';
import { useAuthStore } from '@/stores/auth';
import type { ProductPackage, Resource } from '@/types/system';
import PackageView from './index.vue';

vi.mock('@/api/package', () => ({
  createPackage: vi.fn(),
  deletePackage: vi.fn(),
  getPackage: vi.fn(),
  getPackagePage: vi.fn(),
  getPackageOptions: vi.fn(),
  previewPackageImpact: vi.fn(),
  updatePackage: vi.fn(),
}));
vi.mock('@/api/menu', () => ({
  createMenu: vi.fn(),
  deleteMenu: vi.fn(),
  getMenuTree: vi.fn(),
  getNavigation: vi.fn(),
  updateMenu: vi.fn(),
}));

vi.stubGlobal(
  'ResizeObserver',
  vi.fn(() => ({ observe: vi.fn(), unobserve: vi.fn(), disconnect: vi.fn() })),
);

beforeAll(() => {
  vi.stubGlobal(
    'ResizeObserver',
    vi.fn(() => ({ observe: vi.fn(), unobserve: vi.fn(), disconnect: vi.fn() })),
  );
  Element.prototype.scrollIntoView = vi.fn();
});

enableAutoUnmount(afterEach);

function resources(): Resource[] {
  return [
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
          id: '1100',
          parentId: '1000',
          resourceType: 'MENU',
          scope: 'P',
          resourceCode: 'system:tenant:list',
          resourceName: '租户管理',
          status: 'ACTIVE',
        },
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
        {
          id: '1300',
          parentId: '1000',
          resourceType: 'MENU',
          scope: 'T',
          resourceCode: 'system:role:list',
          resourceName: '角色管理',
          status: 'ACTIVE',
        },
      ],
    },
  ];
}

function pkg(overrides: Partial<ProductPackage> = {}): ProductPackage {
  return {
    id: '501',
    packageCode: 'basic_plan',
    packageName: '基础版',
    remark: '基础套餐',
    resourceIds: ['1200', '1201'],
    menuCount: 1,
    buttonCount: 1,
    apiCount: 0,
    totalResourceCount: 2,
    tenantCount: '0',
    ...overrides,
  };
}

function mountView() {
  const pinia = createPinia();
  const auth = useAuthStore(pinia);
  auth.profile = {
    userId: '10001',
    username: 'admin',
    tenantId: '1',
    tenantCode: 'platform',
    isolation: 'ROW',
    permissions: ['*'],
    roles: ['ROLE_ADMIN'],
    sessionVersion: 0,
  };
  return mount(PackageView, {
    attachTo: document.body,
    global: { plugins: [pinia], directives: { perm: vPerm } },
  });
}

function findButton(container: Element, text: string) {
  return [...container.querySelectorAll('button')].find(
    (button) => button.textContent?.trim() === text,
  ) as HTMLButtonElement | undefined;
}

describe('PackageView', () => {
  beforeEach(() => {
    document.body.innerHTML = '';
    vi.clearAllMocks();
    vi.mocked(getMenuTree).mockResolvedValue(resources());
    vi.mocked(getPackagePage).mockResolvedValue({
      records: [pkg()],
      total: '1',
      pageNum: 1,
      pageSize: 10,
    });
    vi.mocked(createPackage).mockResolvedValue('502');
    vi.mocked(updatePackage).mockResolvedValue({
      packageId: '501',
      addedResources: [],
      removedResources: [],
      addedCount: 0,
      removedCount: 0,
      totalResourceCount: 2,
      affectedTenants: '0',
      roleGrantsToRevoke: '0',
      rolesAffected: '0',
      sessionInvalidatedTenants: '0',
      changed: false,
    });
    vi.mocked(previewPackageImpact).mockResolvedValue({
      packageId: '501',
      addedResources: [],
      removedResources: [],
      addedCount: 0,
      removedCount: 0,
      totalResourceCount: 2,
      affectedTenants: '1',
      roleGrantsToRevoke: '2',
      rolesAffected: '1',
      sessionInvalidatedTenants: '1',
      changed: true,
    });
    vi.mocked(deletePackage).mockResolvedValue(undefined);
  });

  it('waits for a pending menu request before deriving selection and expansion', async () => {
    let resolveTree!: (nodes: Resource[]) => void;
    vi.mocked(getMenuTree).mockReturnValueOnce(
      new Promise((resolve) => {
        resolveTree = resolve;
      }),
    );
    const wrapper = mountView();
    await flushPromises();
    findButton(wrapper.element, '编辑')?.click();
    await flushPromises();
    resolveTree(resources());
    await flushPromises();

    const dialog = document.body.querySelector('.lx-dialog') as HTMLElement;
    expect(getMenuTree).toHaveBeenCalledTimes(1);
    expect(dialog.textContent).toContain('用户管理');
    expect(dialog.textContent).toContain('已选 2 个资源');
  });

  it('restores the existing selection after retrying a failed menu fetch', async () => {
    vi.mocked(getMenuTree).mockRejectedValueOnce(new Error()).mockRejectedValueOnce(new Error());
    const wrapper = mountView();
    await flushPromises();
    findButton(wrapper.element, '编辑')?.click();
    await flushPromises();
    const dialog = document.body.querySelector('.lx-dialog') as HTMLElement;
    expect(findButton(dialog, '保存产品包')?.disabled).toBe(true);
    findButton(dialog, '重试')?.click();
    await flushPromises();
    expect(dialog.textContent).toContain('已选 2 个资源');
    expect(findButton(dialog, '保存产品包')?.disabled).toBe(false);
  });

  it('creates a package from selected menu nodes and filters platform-only resources', async () => {
    const wrapper = mountView();
    await flushPromises();

    await wrapper
      .findAll('button')
      .find((button) => button.text() === '新建产品包')
      ?.trigger('click');
    await flushPromises();

    const dialog = document.body.querySelector('.lx-dialog') as HTMLElement;
    expect(dialog.textContent).toContain('系统管理');
    expect(dialog.textContent).toContain('用户管理');
    expect(dialog.textContent).not.toContain('新建用户');
    expect(dialog.textContent).not.toContain('租户管理');

    findButton(dialog, '展开全部')?.click();
    await flushPromises();
    expect(dialog.textContent).toContain('新建用户');

    findButton(dialog, '收起全部')?.click();
    await flushPromises();
    expect(dialog.textContent).not.toContain('用户管理');

    findButton(dialog, '展开全部')?.click();
    await flushPromises();

    const setInput = (label: string, value: string) => {
      const input = dialog.querySelector(`input[aria-label="${label}"]`) as HTMLInputElement;
      input.value = value;
      input.dispatchEvent(new Event('input', { bubbles: true }));
    };
    setInput('产品包编码', 'pro_plan');
    setInput('产品包名称', '专业版');
    setInput('产品包备注', '包含用户管理');
    await flushPromises();

    const checkbox = dialog.querySelector(
      'input[aria-label="用户管理（system:user:list）"]',
    ) as HTMLInputElement;
    checkbox.click();
    await flushPromises();

    findButton(dialog, '创建产品包')?.click();
    await flushPromises();

    expect(createPackage).toHaveBeenCalledWith({
      packageCode: 'pro_plan',
      packageName: '专业版',
      remark: '包含用户管理',
      resourceIds: ['1200', '1201'],
    });
  });

  it('expands selected paths when editing and shows impact confirmation before update', async () => {
    vi.mocked(getPackagePage).mockResolvedValue({
      records: [pkg({ tenantCount: '2' })],
      total: '1',
      pageNum: 1,
      pageSize: 10,
    });
    const wrapper = mountView();
    await flushPromises();

    const deleteButton = wrapper.find('button[aria-label^="删除 基础版"]');
    expect(deleteButton.attributes('disabled')).toBeDefined();

    await wrapper
      .findAll('button')
      .find((button) => button.text() === '编辑')
      ?.trigger('click');
    await flushPromises();

    let dialog = document.body.querySelector('.lx-dialog') as HTMLElement;
    findButton(dialog, '保存产品包')?.click();
    await flushPromises();

    expect(previewPackageImpact).toHaveBeenCalledWith({
      packageId: '501',
      resourceIds: ['1200', '1201'],
    });
    const dialogs = [...document.body.querySelectorAll('.lx-dialog')];
    dialog = dialogs[dialogs.length - 1] as HTMLElement;
    expect(dialog.textContent).toContain('确认同步产品包变更');
    expect(dialog.textContent).toContain('2 行（1 个角色）');

    findButton(dialog, '确认同步并保存')?.click();
    await flushPromises();

    expect(updatePackage).toHaveBeenCalledWith({
      id: '501',
      packageName: '基础版',
      remark: '基础套餐',
      resourceIds: ['1200', '1201'],
    });
  });
});
