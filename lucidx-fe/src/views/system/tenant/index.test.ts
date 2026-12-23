import { createPinia } from 'pinia';
import { enableAutoUnmount, flushPromises, mount } from '@vue/test-utils';
import { afterEach, beforeAll, beforeEach, describe, expect, it, vi } from 'vitest';
import { useAuthStore } from '@/stores/auth';
import { vPerm } from '@/directives/permission';
import * as tenants from '@/api/tenant';
import TenantView from './index.vue';

vi.mock('vue-router', () => ({ useRouter: () => ({ push: vi.fn() }) }));
vi.mock('@/api/tenant', () => ({
  getTenantPage: vi.fn(),
  getTenant: vi.fn(),
  createTenant: vi.fn(),
  updateTenant: vi.fn(),
  changeTenantStatus: vi.fn(),
  deleteTenant: vi.fn(),
  getTenantDeletion: vi.fn(),
}));
enableAutoUnmount(afterEach);
beforeAll(() => {
  vi.stubGlobal(
    'ResizeObserver',
    vi.fn(() => ({ observe: vi.fn(), unobserve: vi.fn(), disconnect: vi.fn() })),
  );
});
const company = {
  id: '91',
  tenantCode: 'acme_1',
  tenantName: '测试企业',
  tenantType: 'ENTERPRISE',
  isolationMode: 'ROW',
  sessionVersion: '12',
  status: 'ACTIVE',
  contactPerson: '测试联系人',
  contactPhone: '021-123456',
  boundDomain: 'acme.example.org',
  expireAt: '2032-06-11T16:15:35Z',
  maxUsers: 3,
  usedAccounts: '2',
  revision: 'rev1',
};
const platform = {
  ...company,
  id: '1',
  tenantCode: 'platform',
  tenantType: 'PLATFORM',
  tenantName: '平台租户',
  expireAt: undefined,
};
const result = {
  records: [company, platform],
  total: '2',
  pageNum: 1,
  pageSize: 10,
  provisioningEnabled: true,
};
const deletion = {
  tenantId: company.id,
  tenantName: company.tenantName,
  tenantCode: company.tenantCode,
  revision: 'rev1',
  blockers: [],
};
function btn(name: string, root: ParentNode = document.body) {
  return Array.from(root.querySelectorAll<HTMLButtonElement>('button')).find(
    (b) => b.textContent?.trim() === name,
  );
}
function row(name: string) {
  return [...document.querySelectorAll<HTMLTableRowElement>('tbody tr')].find((n) =>
    n.textContent?.includes(name),
  )!;
}
function dialog() {
  return document.body.querySelector<HTMLElement>('[role=dialog]')!;
}
function change(input: HTMLInputElement, value: string) {
  input.value = value;
  input.dispatchEvent(new Event('input', { bubbles: true }));
}
async function open(name: string, target = 'acme_1') {
  btn(name, row(target))!.click();
  await flushPromises();
}
async function show(admin = true, permissions = ['*']) {
  const pinia = createPinia();
  useAuthStore(pinia).profile = {
    userId: '1',
    tenantId: '1',
    tenantCode: 'platform',
    username: 'admin',
    roles: admin ? ['ROLE_ADMIN'] : ['PROVISIONER'],
    permissions,
    sessionVersion: 0,
    isolation: 'ROW',
  };
  const view = mount(TenantView, {
    attachTo: document.body,
    global: { plugins: [pinia], directives: { perm: vPerm } },
  });
  await flushPromises();
  return view;
}
beforeEach(() => {
  document.body.innerHTML = '';
  vi.resetAllMocks();
  vi.mocked(tenants.getTenantPage).mockResolvedValue(result);
  vi.mocked(tenants.getTenant).mockResolvedValue(company);
  vi.mocked(tenants.getTenantDeletion).mockResolvedValue(deletion);
  vi.mocked(tenants.createTenant).mockResolvedValue('93');
});
describe('租户管理', () => {
  it('平台租户保留查看和资料编辑，隐藏停用、删除、产品包和新建平台类型', async () => {
    await show();
    for (const action of ['停用', '删除', '产品包'])
      expect(btn(action, row('平台租户'))).toBeUndefined();
    expect(btn('开通租户')).toBeUndefined();
    expect(btn('查看详情', row('平台租户'))).toBeDefined();
    btn('新建租户')!.click();
    await flushPromises();
    expect(dialog().textContent).toContain('不会创建管理员');
    expect(dialog().querySelector('[aria-label="租户类型"]')).toBeNull();
  });
  it('开通要求服务端开关和交付授权，管理员及部分权限不展示开通按钮', async () => {
    const partial = await show(false, [
      'system:tenant:list',
      'system:tenant:create',
      'system:tenant:assign-package',
    ]);
    expect(btn('开通租户')).toBeUndefined();
    partial.unmount();
    const enabled = await show(false);
    expect(btn('开通租户')).toBeDefined();
    enabled.unmount();
    vi.mocked(tenants.getTenantPage).mockResolvedValue({ ...result, provisioningEnabled: false });
    const disabled = await show(false);
    expect(btn('开通租户')).toBeUndefined();
    expect(disabled.text()).toContain('未启用');
  });
  it('查看权限只显示详情，详情读取失败可以重试', async () => {
    vi.mocked(tenants.getTenant).mockRejectedValueOnce(new Error('读取失败'));
    await show(false, ['system:tenant:list']);
    for (const action of ['编辑', '删除', '产品包', '停用', '新建租户'])
      expect(btn(action)).toBeUndefined();
    await open('查看详情');
    expect(dialog().querySelector('[role=alert]')).not.toBeNull();
    btn('重试', dialog())!.click();
    await flushPromises();
    expect(dialog().textContent).toContain('acme.example.org');
    expect(btn('保存', dialog())).toBeUndefined();
  });
  it('只改联系人时保留实际到期时刻和账号额度，按东八区展示日期', async () => {
    await show();
    await open('编辑');
    expect(tenants.getTenant).toHaveBeenCalledWith('91');
    expect(dialog().querySelector<HTMLInputElement>('input[type=date]')!.value).toBe('2032-06-12');
    change(dialog().querySelector('[aria-label=联系人]')!, '  李工 ');
    await flushPromises();
    expect(btn('保存', dialog())!.disabled).toBe(false);
    btn('保存', dialog())!.click();
    await flushPromises();
    expect(tenants.updateTenant).toHaveBeenCalledWith(
      expect.objectContaining({
        id: '91',
        contactPerson: '李工',
        expireAt: company.expireAt,
        maxUsers: 3,
        expectedRevision: 'rev1',
      }),
    );
  });
  it('清空限制使用明确的空值，平台编辑不能设置过期时间', async () => {
    await show();
    await open('编辑');
    change(dialog().querySelector('[aria-label=账号额度]')!, '');
    change(dialog().querySelector('input[type=date]')!, '');
    await flushPromises();
    btn('保存', dialog())!.click();
    await flushPromises();
    expect(tenants.updateTenant).toHaveBeenCalledWith(
      expect.objectContaining({ expireAt: null, maxUsers: null }),
    );
    vi.mocked(tenants.getTenant).mockResolvedValue(platform);
    await open('编辑', '平台租户');
    expect(dialog().querySelector('input[type=date]')).toBeNull();
  });
  it('不接受小数、溢出或低于现有账号数的额度', async () => {
    await show();
    await open('编辑');
    for (const v of ['1', '0', '-1', '1.5', '1e3', '2147483648']) {
      change(dialog().querySelector('[aria-label=账号额度]')!, v);
      await flushPromises();
      btn('保存', dialog())!.click();
      await flushPromises();
      expect(tenants.updateTenant).not.toHaveBeenCalled();
      expect(dialog().querySelector('[role=alert]')?.textContent).toContain('额度');
    }
  });
  it('启停前显示租户及会话影响，取消不写入，重复点击不会提交两次', async () => {
    await show();
    await open('停用');
    expect(tenants.changeTenantStatus).not.toHaveBeenCalled();
    expect(dialog().textContent).toContain('acme_1');
    expect(dialog().textContent).toContain('重新登录');
    btn('取消', dialog())!.click();
    await flushPromises();
    expect(tenants.changeTenantStatus).not.toHaveBeenCalled();
    await open('停用');
    const confirm = btn('确认停用', dialog())!;
    confirm.click();
    confirm.click();
    await flushPromises();
    expect(tenants.changeTenantStatus).toHaveBeenCalledTimes(1);
    expect(tenants.changeTenantStatus).toHaveBeenCalledWith('91', 'DISABLED', 'rev1');
  });
  it('删除预检失败、存在关联、输入编码错误时都不会误删除', async () => {
    vi.mocked(tenants.getTenantDeletion)
      .mockRejectedValueOnce(new Error('超时'))
      .mockResolvedValueOnce({ ...deletion, blockers: ['仍有角色'] });
    await show();
    await open('删除');
    expect(btn('确认删除', dialog())?.disabled ?? true).toBe(true);
    btn('重试', dialog())!.click();
    await flushPromises();
    expect(dialog().textContent).toContain('仍有角色');
    expect(btn('确认删除', dialog())?.disabled ?? true).toBe(true);
    btn('取消', dialog())!.click();
    await flushPromises();
    await open('删除');
    const code = dialog().querySelector<HTMLInputElement>('[aria-label=确认租户编码]')!;
    change(code, 'acme');
    await flushPromises();
    expect(btn('确认删除', dialog())!.disabled).toBe(true);
    expect(tenants.deleteTenant).not.toHaveBeenCalled();
    change(code, 'acme_1');
    await flushPromises();
    btn('确认删除', dialog())!.click();
    await flushPromises();
    expect(tenants.deleteTenant).toHaveBeenCalledWith('91', 'rev1');
  });
  it('首屏延迟时及时查询并忽略旧响应，失败收起过期列表', async () => {
    let finish!: (r: typeof result) => void;
    vi.mocked(tenants.getTenantPage)
      .mockReturnValueOnce(
        new Promise<typeof result>((r) => {
          finish = r;
        }),
      )
      .mockResolvedValueOnce({ ...result, records: [company], total: '1' })
      .mockRejectedValueOnce(new Error('超时'));
    const view = await show();
    await view.get('[aria-label=租户关键字]').setValue('acme_1');
    btn('查询')!.click();
    await flushPromises();
    finish(result);
    await flushPromises();
    expect(row('acme_1')).toBeTruthy();
    expect(row('平台租户')).toBeUndefined();
    btn('重置')!.click();
    await flushPromises();
    expect(view.find('tbody').exists()).toBe(false);
    expect(btn('新建租户')!.disabled).toBe(true);
    btn('重新加载')!.click();
    await flushPromises();
    expect(row('平台租户')).toBeTruthy();
  });
});
