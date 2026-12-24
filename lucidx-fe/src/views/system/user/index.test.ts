import { createPinia } from 'pinia';
import { enableAutoUnmount, flushPromises, mount } from '@vue/test-utils';
import { afterEach, beforeAll, beforeEach, describe, expect, it, vi } from 'vitest';
import { createMemoryHistory, createRouter } from 'vue-router';
import { getRolePage } from '@/api/role';
import * as users from '@/api/user';
import { useAuthStore } from '@/stores/auth';
import { vPerm } from '@/directives/permission';
import UserView from './index.vue';

vi.mock('@/api/user', () => ({
  getUserPage: vi.fn(),
  getUser: vi.fn(),
  getUserRoleBindings: vi.fn(),
  bindUserRoles: vi.fn(),
  resetUserPassword: vi.fn(),
  deleteUser: vi.fn(),
  exportUsers: vi.fn(),
  getUserFieldPolicy: vi.fn(),
}));
vi.mock('@/api/role', () => ({ getRolePage: vi.fn() }));
enableAutoUnmount(afterEach);
beforeAll(() => {
  vi.stubGlobal(
    'ResizeObserver',
    vi.fn(() => ({ observe: vi.fn(), unobserve: vi.fn(), disconnect: vi.fn() })),
  );
});
const account = {
  id: '101',
  username: 'lucid.test',
  nickname: '测试成员',
  tenantCode: 'fixture',
  tenantName: '演示租户',
  status: 'ACTIVE',
};
const page = {
  records: [account],
  pageNum: 1,
  pageSize: 10,
  total: '1',
  readOnly: false,
  usedAccounts: '1',
  maxUsers: 3,
};
const assigned = {
  id: '9007199254740995',
  roleCode: 'ARCHIVE',
  roleName: '已绑定角色',
  status: 'ACTIVE',
};
const candidate = {
  id: '42',
  roleCode: 'SUPPORT',
  roleName: '可用角色',
  status: 'ACTIVE',
  protectedRole: false,
  dataScope: 'SELF',
};
function btn(label: string, root: ParentNode = document.body) {
  return [...root.querySelectorAll<HTMLButtonElement>('button')].find(
    (item) => item.textContent?.trim() === label,
  );
}
function dialog() {
  return document.querySelector<HTMLElement>('[role="dialog"]')!;
}
function set(el: HTMLInputElement, value: string) {
  el.value = value;
  el.dispatchEvent(new Event('input', { bubbles: true }));
}
async function show(platform = false) {
  const pinia = createPinia();
  useAuthStore(pinia).profile = {
    userId: '12',
    tenantId: platform ? '1' : '2',
    tenantCode: platform ? 'platform' : 'fixture',
    username: 'admin',
    roles: platform ? ['ROLE_ADMIN'] : ['TENANT_ADMIN'],
    permissions: ['*'],
    sessionVersion: 0,
    isolation: 'ROW',
  };
  const wrapper = mount(UserView, {
    attachTo: document.body,
    global: { plugins: [pinia], directives: { perm: vPerm } },
  });
  await flushPromises();
  return wrapper;
}
beforeEach(() => {
  document.body.innerHTML = '';
  vi.resetAllMocks();
  vi.mocked(users.getUserPage).mockResolvedValue(page);
  vi.mocked(users.getUser).mockResolvedValue({ ...account, roleIds: [assigned.id] });
  vi.mocked(users.getUserRoleBindings).mockResolvedValue({
    userId: account.id,
    readOnly: false,
    roles: [assigned],
  });
  vi.mocked(getRolePage).mockResolvedValue({
    records: [candidate],
    total: 1,
    pageNum: 1,
    pageSize: 20,
  });
});

describe('用户管理', () => {
  it('从 URL 恢复查询条件，并为只读操作列保留自适应宽度', async () => {
    vi.mocked(users.getUserPage).mockResolvedValue({ ...page, total: '120', readOnly: true });
    const pinia = createPinia();
    useAuthStore(pinia).profile = {
      userId: '12',
      tenantId: '1',
      tenantCode: 'platform',
      username: 'admin',
      roles: ['ROLE_ADMIN'],
      permissions: ['*'],
      sessionVersion: 0,
      isolation: 'ROW',
    };
    const router = createRouter({
      history: createMemoryHistory(),
      routes: [
        { path: '/system/user', name: 'system:user:list', component: { template: '<div />' } },
      ],
    });
    await router.push(
      '/system/user?user_page=2&user_size=20&user_keyword=restored&user_status=ACTIVE&user_sort=username&user_direction=desc',
    );
    await router.isReady();
    const wrapper = mount(UserView, {
      attachTo: document.body,
      global: { plugins: [pinia, router], directives: { perm: vPerm } },
    });
    await flushPromises();

    expect(wrapper.get('input[aria-label="用户关键字"]').element.value).toBe('restored');
    expect(vi.mocked(users.getUserPage).mock.calls.at(-1)?.[0]).toMatchObject({
      pageNum: 2,
      pageSize: 20,
      orderBy: 'username',
      orderDirection: 'DESC',
      filters: { keyword: 'restored', status: 'ACTIVE' },
    });
    expect(wrapper.get('th[data-column="username"]').attributes('aria-sort')).toBe('descending');
    expect(wrapper.get('th[data-column="actions"]').attributes('style')).toContain('width: auto');
    expect(btn('新建用户')).toBeUndefined();
    expect(btn('编辑')).toBeUndefined();
    wrapper.unmount();
  });

  it('新查询失败时收起旧用户、额度和分页，重试沿用已提交的条件', async () => {
    vi.mocked(users.getUserPage)
      .mockResolvedValueOnce({ ...page, total: '1001', usedAccounts: '3' })
      .mockRejectedValueOnce(new Error('读取失败'))
      .mockResolvedValueOnce({ ...page, records: [{ ...account, username: 'retried' }] });
    const wrapper = await show();
    expect(wrapper.text()).toContain('lucid.test');
    await wrapper.get('input[aria-label="用户关键字"]').setValue('retried');
    btn('查询')!.click();
    await flushPromises();
    expect(wrapper.get('[role="alert"]').text()).toContain('加载失败');
    expect(wrapper.text()).not.toContain('lucid.test');
    expect(wrapper.text()).not.toContain('额度已满');
    expect(wrapper.text()).not.toContain('导出最多');
    expect(wrapper.find('nav[aria-label="分页"]').exists()).toBe(false);
    expect(btn('新建用户')!.disabled).toBe(true);
    expect(btn('导出用户')!.disabled).toBe(true);
    btn('重新加载')!.click();
    await flushPromises();
    expect(vi.mocked(users.getUserPage).mock.calls.at(-1)?.[0].filters?.keyword).toBe('retried');
    expect(wrapper.text()).toContain('retried');
    expect(wrapper.find('nav[aria-label="分页"]').exists()).toBe(true);
  });
  it('列表已滚动时，换页、切换每页条数和重新筛选都回到首条记录', async () => {
    vi.mocked(users.getUserPage).mockResolvedValue({ ...page, total: '120' });
    const wrapper = await show();
    const scroll = wrapper.get('.lx-data-table__scroll').element;
    scroll.scrollTop = 555;
    await wrapper.get('button[aria-label="下一页"]').trigger('click');
    await flushPromises();
    expect(scroll.scrollTop).toBe(0);
    scroll.scrollTop = 222;
    wrapper.getComponent({ name: 'LxPagination' }).vm.$emit('update:size', 50);
    await flushPromises();
    expect(scroll.scrollTop).toBe(0);
    scroll.scrollTop = 151;
    await wrapper.get('input[aria-label="用户关键字"]').setValue('测试成员');
    btn('查询')!.click();
    await flushPromises();
    expect(scroll.scrollTop).toBe(0);
  });
  it('首屏未返回时允许提交新条件，迟到的首屏不能覆盖查询结果或账号额度', async () => {
    let finish!: (result: typeof page) => void;
    vi.mocked(users.getUserPage)
      .mockReturnValueOnce(
        new Promise<typeof page>((resolve) => {
          finish = resolve;
        }),
      )
      .mockResolvedValueOnce({
        ...page,
        records: [{ ...account, username: 'new.result' }],
        usedAccounts: '3',
      });
    const wrapper = await show();
    await wrapper.get('input[aria-label="用户关键字"]').setValue('new.result');
    expect(btn('查询')!.disabled).toBe(false);
    btn('查询')!.click();
    await flushPromises();
    expect(wrapper.text()).toContain('new.result');
    finish(page);
    await flushPromises();
    expect(wrapper.text()).not.toContain('lucid.test');
    expect(wrapper.text()).toContain('额度已满');
  });
  it('平台总览标注租户，只展示查看入口，不开放跨租户写入或导出', async () => {
    vi.mocked(users.getUserPage).mockResolvedValue({ ...page, readOnly: true });
    const wrapper = await show(true);
    expect(wrapper.text()).toContain('全租户只读');
    expect(wrapper.text()).toContain('演示租户');
    for (const name of ['新建用户', '编辑', '组织归属', '企业身份', '重置密码', '删除', '导出用户'])
      expect(btn(name)).toBeUndefined();
    btn('查看详情')!.click();
    await flushPromises();
    expect(dialog().textContent).toContain('lucid.test');
    expect(btn('保存', dialog())).toBeUndefined();
  });
  it('即使当前筛选结果为空，额度已满也不能再新建', async () => {
    vi.mocked(users.getUserPage).mockResolvedValue({
      ...page,
      total: 0,
      records: [],
      usedAccounts: '3',
    });
    const wrapper = await show();
    expect(btn('新建用户')!.disabled).toBe(true);
    expect(wrapper.text()).toContain('额度已满');
  });
  it('导出沿用已执行的筛选条件，框内未提交的输入不能改变 CSV 范围', async () => {
    vi.mocked(users.exportUsers).mockRejectedValue(new Error('导出被拒'));
    const wrapper = await show();
    const input = wrapper.get('input[aria-label="用户关键字"]');
    await input.setValue('  已查询  ');
    btn('查询')!.click();
    await flushPromises();
    await input.setValue('仍在输入');
    btn('导出用户')!.click();
    await flushPromises();
    expect(users.exportUsers).toHaveBeenCalledWith('已查询', '');
    expect(wrapper.text()).toContain('导出被拒');
  });
  it('保留候选页外的已绑定角色并且未更改时不提交', async () => {
    await show();
    btn('角色')!.click();
    await flushPromises();
    expect(dialog().textContent).toContain('已绑定角色');
    expect(btn('保存', dialog())!.disabled).toBe(true);
    dialog().querySelector<HTMLInputElement>('input[type="checkbox"][value="42"]')!.click();
    await flushPromises();
    btn('保存', dialog())!.click();
    await flushPromises();
    expect(users.bindUserRoles).toHaveBeenCalledWith(
      '101',
      expect.arrayContaining([assigned.id, '42']),
      [assigned.id],
    );
  });
  it('绑定读取失败保留弹窗并禁止保存，重试后才允许勾选', async () => {
    vi.mocked(users.getUserRoleBindings).mockRejectedValueOnce(new Error('角色读取失败'));
    await show();
    btn('角色')!.click();
    await flushPromises();
    expect(dialog().textContent).toContain('角色读取失败');
    expect(btn('保存', dialog())!.disabled).toBe(true);
    btn('重试', dialog())!.click();
    await flushPromises();
    expect(dialog().textContent).toContain('已绑定角色');
    expect(users.bindUserRoles).not.toHaveBeenCalled();
  });
  it('重置密码要求两次一致，取消或关闭后不保留输入', async () => {
    await show();
    btn('重置密码')!.click();
    await flushPromises();
    const inputs = dialog().querySelectorAll<HTMLInputElement>('input[type="password"]');
    expect(inputs).toHaveLength(2);
    set(inputs[0], crypto.randomUUID());
    set(inputs[1], crypto.randomUUID());
    btn('确认重置', dialog())!.click();
    await flushPromises();
    expect(users.resetUserPassword).not.toHaveBeenCalled();
    expect(dialog().textContent).toContain('不一致');
    btn('取消', dialog())!.click();
    await flushPromises();
    btn('重置密码')!.click();
    await flushPromises();
    expect(dialog().querySelector<HTMLInputElement>('input[type="password"]')!.value).toBe('');
  });
  it('避免对当前登录账号误删', async () => {
    vi.mocked(users.getUserPage).mockResolvedValue({
      ...page,
      records: [{ ...account, id: '12' }],
    });
    await show();
    expect(btn('删除')?.disabled).toBe(true);
  });
  it('删除用户展示账号并允许取消', async () => {
    await show();
    btn('删除')!.click();
    await flushPromises();
    expect(dialog().textContent).toContain(account.username);
    btn('取消', dialog())!.click();
    await flushPromises();
    expect(users.deleteUser).not.toHaveBeenCalled();
  });
});
