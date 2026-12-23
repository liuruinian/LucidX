import { createPinia } from 'pinia';
import { enableAutoUnmount, flushPromises, mount } from '@vue/test-utils';
import { afterEach, beforeAll, beforeEach, describe, expect, it, vi } from 'vitest';
import { getMenuTree } from '@/api/menu';
import {
  createPackage,
  deletePackage,
  getPackagePage,
  getPackage,
  getPackageSubscribers,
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
  getPackageSubscribers: vi.fn(),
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

function pkg(overrides: Partial<ProductPackage> = {}) {
  return {
    id: '501',
    packageCode: 'basic_plan',
    packageName: '基础版',
    remark: '基础套餐',
    menuCount: 1,
    buttonCount: 1,
    apiCount: 0,
    totalResourceCount: 2,
    tenantCount: '0',
    ...overrides,
    revision: overrides.revision ?? 'rev1',
    resourceIds: overrides.resourceIds ?? ['1200', '1201'],
  };
}

function mountView(permissions = ['*']) {
  const pinia = createPinia();
  const auth = useAuthStore(pinia);
  auth.profile = {
    userId: '10001',
    username: 'admin',
    tenantId: '1',
    tenantCode: 'platform',
    isolation: 'ROW',
    permissions,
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

function modal() {
  return [...document.body.querySelectorAll<HTMLElement>('.lx-dialog')].at(-1)!;
}
function setField(container: Element, name: string, value: string) {
  const input = container.querySelector<HTMLInputElement>('input[aria-label="' + name + '"]')!;
  input.value = value;
  input.dispatchEvent(new Event('input', { bubbles: true }));
}
async function press(container: Element, label: string) {
  const button = findButton(container, label);
  expect(button, label).toBeDefined();
  button!.click();
  await flushPromises();
}

describe('PackageView', () => {
  beforeEach(() => {
    document.body.innerHTML = '';
    vi.resetAllMocks();
    vi.mocked(getPackage).mockResolvedValue(pkg());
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
      impactRevision: 'check1',
      addedResources: [],
      removedResources: ['1201'],
      addedCount: 0,
      removedCount: 1,
      totalResourceCount: 1,
      affectedTenants: '1',
      roleGrantsToRevoke: '2',
      rolesAffected: '1',
      sessionInvalidatedTenants: '1',
      changed: true,
    });
    vi.mocked(deletePackage).mockResolvedValue(undefined);
  });

  it('列表对分类统计之外的历史资源标明待核对数量，正常产品包不提示', async () => {
    vi.mocked(getPackagePage).mockResolvedValue({
      records: [
        pkg({ resourceIds: ['1200', '9999'], buttonCount: 0 }),
        pkg({ id: '502', packageCode: 'complete' }),
      ],
      total: '2',
      pageNum: 1,
      pageSize: 10,
    });
    const view = mountView();
    await flushPromises();
    const rows = view.findAll('tbody tr');
    expect(rows[0]!.text()).toContain('1 项待核对');
    expect(rows[1]!.text()).not.toContain('待核对');
  });

  it('仅查看套餐时不请求无权查看的菜单目录或企业身份，也不能复制或写入', async () => {
    const view = mountView(['system:package:list']);
    await flushPromises();
    expect(getMenuTree).not.toHaveBeenCalled();
    for (const name of ['新建产品包', '编辑', '复制', '删除'])
      expect(findButton(view.element, name)).toBeUndefined();
    await press(view.element, '详情');
    expect(modal().textContent).toContain('基础套餐');
    expect(modal().textContent).toContain('无菜单目录查看权限');
    expect(getMenuTree).not.toHaveBeenCalled();
    expect(getPackageSubscribers).not.toHaveBeenCalled();
  });

  it('复制读取最新快照且必须另填编码，成功后只调用新增', async () => {
    const view = mountView();
    await flushPromises();
    await press(view.element, '复制');
    expect(getPackage).toHaveBeenCalledWith('501');
    expect(modal().querySelector<HTMLInputElement>('input[aria-label="产品包编码"]')!.value).toBe(
      '',
    );
    expect(modal().textContent).toContain('已选 2 个资源');
    await press(modal(), '创建产品包');
    expect(createPackage).not.toHaveBeenCalled();
    setField(modal(), '产品包编码', ' copy_plan ');
    setField(modal(), '产品包名称', ' 复制版 ');
    await flushPromises();
    await press(modal(), '创建产品包');
    expect(createPackage).toHaveBeenCalledWith({
      packageCode: 'copy_plan',
      packageName: '复制版',
      remark: '基础套餐',
      resourceIds: ['1200', '1201'],
    });
    expect(updatePackage).not.toHaveBeenCalled();
  });

  it('只回显目录中存在的资源时，必须先核对缺失项才能继续', async () => {
    vi.mocked(getPackage).mockResolvedValue(pkg({ resourceIds: ['1200', '99999'] }));
    const view = mountView();
    await flushPromises();
    await press(view.element, '编辑');
    expect(modal().textContent).toContain('不在当前企业资源目录');
    setField(modal(), '产品包备注', '修改了备注');
    await flushPromises();
    expect(findButton(modal(), '保存产品包')?.disabled).toBe(true);
    expect(previewPackageImpact).not.toHaveBeenCalled();
  });

  it('列表查询失败后收起旧数据，点击重新加载沿用上次提交条件', async () => {
    const view = mountView();
    await flushPromises();
    vi.mocked(getPackagePage).mockRejectedValueOnce(new Error('读取失败'));
    await view.get('[aria-label=产品包关键字]').setValue('  basic  ');
    await press(view.element, '查询');
    expect(view.find('tbody').exists()).toBe(false);
    await press(view.element, '重新加载');
    expect(vi.mocked(getPackagePage).mock.calls.at(-1)?.[0].filters.keyword).toBe('basic');
    expect(view.text()).toContain('基础版');
  });

  it('删除前再次核对绑定关系，编码不符或变为已绑定时禁止删除', async () => {
    const view = mountView();
    await flushPromises();
    vi.mocked(getPackage).mockResolvedValueOnce(pkg({ tenantCount: '1' }));
    await press(view.element, '删除');
    expect(modal().textContent).toContain('已绑定');
    expect(findButton(modal(), '确认删除')?.disabled ?? true).toBe(true);
    await press(modal(), '取消');
    await press(view.element, '删除');
    setField(modal(), '确认产品包编码', 'basic');
    await flushPromises();
    expect(findButton(modal(), '确认删除')?.disabled).toBe(true);
    expect(deletePackage).not.toHaveBeenCalled();
    setField(modal(), '确认产品包编码', 'basic_plan');
    await flushPromises();
    await press(modal(), '确认删除');
    expect(deletePackage).toHaveBeenCalledWith('501', 'rev1');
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

  it('绑定企业清单独立检查租户查看权限，支持按名称编码分页检索', async () => {
    vi.mocked(getPackagePage).mockResolvedValue({ records: [pkg({ tenantCount: '1' })], total: 1 });
    vi.mocked(getPackageSubscribers).mockResolvedValue({
      records: [{ tenantId: '51', tenantCode: 'sample', tenantName: '示例企业', status: 'ACTIVE' }],
      total: 1,
    });
    const noPermission = mountView(['system:package:list']);
    await flushPromises();
    expect(findButton(noPermission.element, '1 家')).toBeUndefined();
    noPermission.unmount();
    const view = mountView();
    await flushPromises();
    await press(view.element, '1 家');
    expect(modal().textContent).toContain('示例企业');
    setField(modal(), '绑定企业关键字', '  sample  ');
    await flushPromises();
    await press(modal(), '查询');
    expect(vi.mocked(getPackageSubscribers).mock.calls.at(-1)?.[0]).toBe('501');
    expect(vi.mocked(getPackageSubscribers).mock.calls.at(-1)?.[1].filters.keyword).toBe('sample');
  });

  it('绑定企业在翻页期间被解绑，末页消失时按已提交的筛选回到有效页', async () => {
    const companies = Array.from({ length: 10 }, (_, index) => ({
      tenantId: String(51 + index),
      tenantCode: 'sample_' + index,
      tenantName: '示例企业' + index,
      status: 'ACTIVE' as const,
    }));
    vi.mocked(getPackagePage).mockResolvedValue({
      records: [pkg({ tenantCount: '11' })],
      total: 1,
    });
    vi.mocked(getPackageSubscribers)
      .mockResolvedValueOnce({ records: companies, total: '11' })
      .mockResolvedValueOnce({ records: companies, total: '11' })
      .mockResolvedValueOnce({ records: [], total: '10' })
      .mockResolvedValue({ records: companies, total: '10' });
    const view = mountView();
    await flushPromises();
    await press(view.element, '11 家');
    setField(modal(), '绑定企业关键字', 'sample');
    await press(modal(), '查询');
    setField(modal(), '绑定企业关键字', '未提交的条件');
    await press(modal(), '2');
    expect(modal().textContent).toContain('示例企业0');
    expect(modal().textContent).not.toContain('没有匹配的企业');
    expect(modal().textContent).toContain('1–10');
    expect(vi.mocked(getPackageSubscribers).mock.calls.at(-1)?.[1]).toMatchObject({
      pageNum: 1,
      filters: { keyword: 'sample' },
    });
  });

  it('最后一家企业已在其他窗口解绑，关闭清单后列表同步并解锁删除', async () => {
    vi.mocked(getPackagePage)
      .mockResolvedValueOnce({ records: [pkg({ tenantCount: '1' })], total: 1 })
      .mockResolvedValue({ records: [pkg()], total: 1 });
    vi.mocked(getPackageSubscribers).mockResolvedValue({ records: [], total: '0' });
    const view = mountView();
    await flushPromises();
    await press(view.element, '1 家');
    expect(modal().textContent).toContain('目前未绑定任何企业');
    await press(modal(), '关闭');
    expect(view.text()).toContain('未绑定');
    expect(findButton(view.element, '删除')?.disabled).toBe(false);
  });

  it('筛选没有匹配企业时不将筛选结果当作绑定总数', async () => {
    vi.mocked(getPackagePage).mockResolvedValueOnce({
      records: [pkg({ tenantCount: '1' })],
      total: 1,
    });
    vi.mocked(getPackageSubscribers)
      .mockResolvedValueOnce({
        records: [
          { tenantId: '51', tenantCode: 'sample', tenantName: '示例企业', status: 'ACTIVE' },
        ],
        total: '1',
      })
      .mockResolvedValue({ records: [], total: '0' });
    const view = mountView();
    await flushPromises();
    await press(view.element, '1 家');
    setField(modal(), '绑定企业关键字', '其他企业');
    await press(modal(), '查询');
    await press(modal(), '关闭');
    expect(getPackagePage).toHaveBeenCalledTimes(1);
    expect(view.text()).toContain('1 家');
    expect(findButton(view.element, '删除')?.disabled).toBe(true);
  });

  it('restores the existing selection after retrying a failed menu fetch', async () => {
    vi.mocked(getMenuTree).mockRejectedValueOnce(new Error('读取失败'));
    const wrapper = mountView();
    await flushPromises();
    findButton(wrapper.element, '编辑')?.click();
    await flushPromises();
    const dialog = document.body.querySelector('.lx-dialog') as HTMLElement;
    expect(findButton(dialog, '保存产品包')?.disabled).toBe(true);
    findButton(dialog, '重试')?.click();
    await flushPromises();
    expect(dialog.textContent).toContain('已选 2 个资源');
    expect(findButton(dialog, '保存产品包')?.disabled).toBe(true);
    setField(dialog, '产品包备注', '更新');
    await flushPromises();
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
    vi.mocked(getPackage).mockResolvedValue(pkg({ tenantCount: '2' }));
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
    expect(findButton(dialog, '保存产品包')?.disabled).toBe(true);
    dialog.querySelector<HTMLInputElement>('input[aria-label^="新建用户（"]')!.click();
    await flushPromises();
    findButton(dialog, '保存产品包')?.click();
    await flushPromises();

    expect(previewPackageImpact).toHaveBeenCalledWith({
      packageId: '501',
      resourceIds: ['1200'],
      expectedRevision: 'rev1',
    });
    const dialogs = [...document.body.querySelectorAll('.lx-dialog')];
    dialog = dialogs[dialogs.length - 1] as HTMLElement;
    expect(dialog.textContent).toContain('确认同步产品包变更');
    expect(dialog.textContent).toContain('2 行（1 个角色）');

    expect(findButton(dialog, '确认同步并保存')?.disabled).toBe(true);
    dialog.querySelector<HTMLInputElement>('[aria-label="确认回收资源"]')!.click();
    await flushPromises();
    findButton(dialog, '确认同步并保存')?.click();
    await flushPromises();

    expect(updatePackage).toHaveBeenCalledWith({
      expectedImpact: expect.objectContaining({
        impactRevision: 'check1',
        removedResources: ['1201'],
      }),
      id: '501',
      packageName: '基础版',
      remark: '基础套餐',
      resourceIds: ['1200'],
      expectedRevision: 'rev1',
    });
  });
});
