import { AxiosError } from 'axios';
import { createPinia } from 'pinia';
import { enableAutoUnmount, flushPromises, mount } from '@vue/test-utils';
import { afterEach, beforeAll, beforeEach, describe, expect, it, vi } from 'vitest';
import { createMemoryHistory, createRouter, routerKey } from 'vue-router';
import { createMenu, deleteMenu, getMenuTree, getNavigation, updateMenu } from '@/api/menu';
import LxSelect from '@/components/ui/LxSelect.vue';
import { toasts } from '@/composables/useToast';
import { vPerm } from '@/directives/permission';
import { useAuthStore } from '@/stores/auth';
import { useMenuStore } from '@/stores/menu';
import type { Resource } from '@/types/system';
import MenuView from './index.vue';

vi.mock('@/api/menu', () => ({
  createMenu: vi.fn(),
  deleteMenu: vi.fn(),
  getNavigation: vi.fn(),
  getMenuTree: vi.fn(),
  updateMenu: vi.fn(),
}));

enableAutoUnmount(afterEach);

beforeAll(() => {
  vi.stubGlobal(
    'ResizeObserver',
    vi.fn(() => ({ observe: vi.fn(), unobserve: vi.fn(), disconnect: vi.fn() })),
  );
  Element.prototype.scrollIntoView = vi.fn();
});

function fixture(): Resource[] {
  return [
    {
      id: '1',
      parentId: '0',
      resourceType: 'DIR',
      scope: 'T',
      resourceCode: 'system',
      resourceName: '系统管理',
      routePath: '/system',
      status: 'ACTIVE',
      children: [
        {
          id: '2',
          parentId: '1',
          resourceType: 'MENU',
          scope: 'P',
          resourceCode: 'system:tenant:list',
          resourceName: '租户管理',
          perms: 'system:tenant:list',
          routePath: '/system/tenant',
          component: 'system/tenant/index',
          status: 'ACTIVE',
          children: [
            {
              id: '21',
              parentId: '2',
              resourceType: 'BUTTON',
              scope: 'P',
              resourceCode: 'system:tenant:create',
              resourceName: '新建租户',
              perms: 'system:tenant:create',
              status: 'ACTIVE',
            },
            {
              id: '22',
              parentId: '2',
              resourceType: 'API',
              scope: 'P',
              resourceCode: 'system:tenant:api:page',
              resourceName: '租户分页',
              perms: 'system:tenant:list',
              httpMethod: 'GET',
              apiPattern: '/system/tenant/page',
              status: 'ACTIVE',
            },
          ],
        },
        {
          id: '3',
          parentId: '1',
          resourceType: 'MENU',
          scope: 'T',
          resourceCode: 'system:user:list',
          resourceName: '用户管理',
          perms: 'system:user:list',
          routePath: '/system/user',
          component: 'system/user/index',
          status: 'ACTIVE',
          children: [
            {
              id: '31',
              parentId: '3',
              resourceType: 'API',
              scope: 'T',
              resourceCode: 'system:user:api:page',
              resourceName: '用户分页',
              perms: 'system:user:list',
              httpMethod: 'GET',
              apiPattern: '/system/user/page',
              status: 'ACTIVE',
            },
          ],
        },
      ],
    },
  ];
}

function withRevisions(nodes: Resource[]): Resource[] {
  return nodes.map((node) => ({
    ...node,
    revision: node.revision ?? '0',
    ...(node.children?.length ? { children: withRevisions(node.children) } : {}),
  }));
}

function setupPinia() {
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
  return pinia;
}

function testRouter() {
  return createRouter({
    history: createMemoryHistory(),
    routes: [{ path: '/', name: 'BasicLayout', component: { template: '<div />' }, children: [] }],
  });
}

function mountView(router = testRouter()) {
  return mount(MenuView, {
    attachTo: document.body,
    global: {
      plugins: [setupPinia()],
      provide: { [routerKey as symbol]: router },
      directives: { perm: vPerm },
    },
  });
}

function findRow(wrapper: ReturnType<typeof mountView>, text: string) {
  return wrapper.findAll('tbody tr').find((row) => row.text().includes(text));
}

function findButton(container: Element, text: string) {
  return [...container.querySelectorAll('button')].find(
    (button) => button.textContent?.trim() === text,
  ) as HTMLButtonElement | undefined;
}

describe('MenuView', () => {
  beforeEach(() => {
    document.body.innerHTML = '';
    sessionStorage.clear();
    toasts.value = [];
    vi.clearAllMocks();
    vi.mocked(getNavigation).mockReset().mockResolvedValue([]);
    vi.mocked(getMenuTree).mockReset().mockResolvedValue(withRevisions(fixture()));
    vi.mocked(createMenu).mockReset().mockResolvedValue('99');
    vi.mocked(updateMenu).mockReset().mockResolvedValue(undefined);
    vi.mocked(deleteMenu).mockReset().mockResolvedValue(undefined);
  });

  it('blocks repeat writes and distinguishes a lost response from a rejected operation', async () => {
    let fail!: (error: Error) => void;
    vi.mocked(updateMenu).mockReturnValueOnce(
      new Promise((_, reject) => {
        fail = reject;
      }),
    );
    const wrapper = mountView();
    await flushPromises();
    findButton(findRow(wrapper, '用户管理')!.element, '编辑')!.click();
    await flushPromises();
    const form = document.querySelector<HTMLFormElement>('#resource-form')!;
    form.requestSubmit();
    form.requestSubmit();
    await flushPromises();
    expect(updateMenu).toHaveBeenCalledTimes(1);
    expect(findButton(document.body, '保存修改')!.disabled).toBe(true);
    fail(new AxiosError('Network Error', 'ERR_NETWORK'));
    await flushPromises();
    expect(document.querySelector('[role="alert"]')?.textContent).toContain('核对');
    expect(document.activeElement?.getAttribute('role')).toBe('alert');
    expect(document.querySelector<HTMLInputElement>('#resource-name')!.value).toBe('用户管理');
    expect(toasts.value.some((item) => item.type === 'success')).toBe(false);
  });

  it('refreshes once without dropping filters, scroll position or the expanded branch', async () => {
    const wrapper = mountView();
    await flushPromises();
    await wrapper.get('[aria-label="展开 租户管理"]').trigger('click');
    const scroll = wrapper.get('.lx-data-table__scroll').element;
    scroll.scrollTop = 340;
    const search = wrapper.get<HTMLInputElement>('input[aria-label="搜索资源"]');
    await search.setValue('租户分页');
    await flushPromises();
    let finish!: (value: Resource[]) => void;
    vi.mocked(getMenuTree).mockReturnValueOnce(
      new Promise((resolve) => {
        finish = resolve;
      }),
    );
    const refresh = wrapper.get('[aria-label="刷新资源树"]');
    await refresh.trigger('click');
    await refresh.trigger('click');
    expect(getMenuTree).toHaveBeenCalledTimes(2);
    expect(findButton(wrapper.element, '新建资源')?.disabled).toBe(true);
    const data = fixture();
    data[0].children![0].children![1].resourceName = '租户分页查询';
    finish(data);
    await flushPromises();
    expect(search.element.value).toBe('租户分页');
    expect(findRow(wrapper, '租户分页查询')).toBeDefined();
    findButton(wrapper.element, '重置筛选')!.click();
    await flushPromises();
    expect(scroll.scrollTop).toBe(340);
    expect(findRow(wrapper, '新建租户')).toBeDefined();
  });

  it('does not allow changes before loading or against a stale tree after a failed refresh', async () => {
    vi.mocked(getMenuTree).mockRejectedValueOnce(new Error('资源加载失败'));
    const wrapper = mountView();
    expect(findButton(wrapper.element, '新建资源')?.disabled).toBe(true);
    await flushPromises();
    expect(findButton(wrapper.element, '新建资源')?.disabled).toBe(true);
    findButton(wrapper.element, '重试')!.click();
    await flushPromises();
    expect(findButton(wrapper.element, '新建资源')?.disabled).toBe(false);
    vi.mocked(getMenuTree).mockRejectedValueOnce(new Error('读取超时'));
    findButton(findRow(wrapper, '用户管理')!.element, '编辑')!.click();
    await flushPromises();
    findButton(document.body, '保存修改')!.click();
    await flushPromises();
    expect(document.querySelector('[role="dialog"]')).toBeNull();
    expect(findButton(findRow(wrapper, '用户管理')!.element, '编辑')?.disabled).toBe(true);
    expect(wrapper.get('[role="alert"]').text()).toContain('读取超时');
    findButton(wrapper.element, '重试')!.click();
    await flushPromises();
    expect(updateMenu).toHaveBeenCalledTimes(1);
    expect(findButton(findRow(wrapper, '用户管理')!.element, '编辑')?.disabled).toBe(false);
  });

  it('refreshes routes from authorized navigation only, keeping save separate from a retry', async () => {
    const router = testRouter();
    const wrapper = mountView(router);
    await flushPromises();
    vi.mocked(getNavigation)
      .mockRejectedValueOnce(new Error('导航超时'))
      .mockResolvedValueOnce([
        {
          id: '3',
          resourceType: 'MENU',
          resourceName: '用户列表',
          resourceCode: 'system:user:list',
          component: 'system/user/index',
          routePath: '/system/user',
        },
      ]);
    findButton(findRow(wrapper, '用户管理')!.element, '编辑')!.click();
    await flushPromises();
    const name = document.querySelector<HTMLInputElement>('#resource-name')!;
    name.value = '用户列表';
    name.dispatchEvent(new Event('input', { bubbles: true }));
    await flushPromises();
    findButton(document.body, '保存修改')!.click();
    await flushPromises();
    expect(document.querySelector('[role="dialog"]')).toBeNull();
    expect(wrapper.get('[role="alert"]').text()).toContain('导航');
    findButton(wrapper.element, '重试导航')!.click();
    await flushPromises();
    expect(updateMenu).toHaveBeenCalledTimes(1);
    expect(router.hasRoute('system:user:list')).toBe(true);
    expect(router.hasRoute('system:tenant:list')).toBe(false);
    expect(useMenuStore().navTree.map((node) => node.resourceName)).toEqual(['用户列表']);
  });

  it('rejects an occupied menu route before sending a write and allows editing its current owner', async () => {
    const wrapper = mountView();
    await flushPromises();
    findButton(findRow(wrapper, '用户管理')!.element, '编辑')!.click();
    await flushPromises();
    const route = document.querySelector<HTMLInputElement>('#resource-route')!;
    const enter = async (value: string) => {
      route.value = value;
      route.dispatchEvent(new Event('input', { bubbles: true }));
      await flushPromises();
      findButton(document.body, '保存修改')!.click();
      await flushPromises();
    };
    await enter('/System/Tenant/');
    expect(updateMenu).not.toHaveBeenCalled();
    expect(document.querySelector('#resource-route-error')?.textContent).toContain('租户管理');
    await enter('/');
    expect(updateMenu).not.toHaveBeenCalled();
    await enter('/system/user');
    expect(updateMenu).toHaveBeenCalledTimes(1);
  });

  it('lets a filtered result reveal only its branch in the unfiltered tree', async () => {
    const wrapper = mountView();
    await flushPromises();
    const search = wrapper.get<HTMLInputElement>('input[aria-label="搜索资源"]');
    await search.setValue('tenant/page');
    await flushPromises();
    await wrapper.get('[aria-label="在树中定位 租户分页"]').trigger('click');
    await flushPromises();
    expect(search.element.value).toBe('');
    expect(findRow(wrapper, '租户分页')).toBeDefined();
    expect(findRow(wrapper, '新建租户')).toBeDefined();
    expect(findRow(wrapper, '用户分页')).toBeUndefined();
  });

  it('highlights matches in the route, component, method and API path', async () => {
    const wrapper = mountView();
    await flushPromises();
    for (const term of ['/system/user', 'tenant/index', 'GET', 'user/page']) {
      await wrapper.get('input[aria-label="搜索资源"]').setValue(term);
      await flushPromises();
      expect(wrapper.findAll('.resource-target mark').map((el) => el.text())).toContain(term);
    }
  });

  it('locates an edited row outside a filter without silently clearing the search', async () => {
    const wrapper = mountView();
    await flushPromises();
    const search = wrapper.get<HTMLInputElement>('input[aria-label="搜索资源"]');
    await search.setValue('新建租户');
    await flushPromises();
    const changed = fixture();
    changed[0].children![0].children![0].resourceName = '开通企业';
    vi.mocked(getMenuTree).mockResolvedValueOnce(changed);
    findButton(findRow(wrapper, '新建租户')!.element, '编辑')!.click();
    await flushPromises();
    const name = document.querySelector<HTMLInputElement>('#resource-name')!;
    name.value = '开通企业';
    name.dispatchEvent(new Event('input', { bubbles: true }));
    await flushPromises();
    findButton(document.body, '保存修改')!.click();
    await flushPromises();
    expect(search.element.value).toBe('新建租户');
    expect(getNavigation).not.toHaveBeenCalled();
    const reveal = findButton(wrapper.element, '清除筛选并定位');
    expect(reveal).toBeDefined();
    reveal!.click();
    await flushPromises();
    expect(search.element.value).toBe('');
    expect(findRow(wrapper, '开通企业')).toBeDefined();
    expect(findRow(wrapper, '用户分页')).toBeUndefined();
  });

  it('collapses menus by default, expands on demand and limits row actions by type', async () => {
    const wrapper = mountView();
    await flushPromises();

    expect(wrapper.findAll('tbody tr')).toHaveLength(3);
    expect(wrapper.find('[data-testid="resource-count"]').text()).toBe('共 6 个资源');

    const dirRow = findRow(wrapper, '系统管理');
    expect(dirRow).toBeDefined();
    expect(findButton(dirRow!.element, '新增下级')).toBeDefined();
    expect(findButton(dirRow!.element, '删除')?.disabled).toBe(true);

    await wrapper.find('button[aria-label="展开 租户管理"]').trigger('click');
    await flushPromises();

    expect(wrapper.findAll('tbody tr')).toHaveLength(5);
    const buttonRow = findRow(wrapper, '新建租户');
    expect(buttonRow).toBeDefined();
    expect(findButton(buttonRow!.element, '新增下级')).toBeUndefined();
    expect(findButton(buttonRow!.element, '删除')?.disabled).toBe(false);

    await wrapper
      .findAll('button')
      .find((button) => button.text() === '收起全部')
      ?.trigger('click');
    await flushPromises();
    expect(wrapper.findAll('tbody tr')).toHaveLength(1);

    await wrapper
      .findAll('button')
      .find((button) => button.text() === '展开全部')
      ?.trigger('click');
    await flushPromises();
    expect(wrapper.findAll('tbody tr')).toHaveLength(6);
  });

  it('keeps ancestor context when filtering and resets back to manual expansion', async () => {
    const wrapper = mountView();
    await flushPromises();

    await wrapper.find('input[aria-label="搜索资源"]').setValue('分页');
    await flushPromises();

    expect(wrapper.findAll('tbody tr')).toHaveLength(5);
    expect(wrapper.findAll('.resource-context-tag')).toHaveLength(3);
    expect(wrapper.find('[data-testid="resource-count"]').text()).toBe('符合 2 条 · 共 6 个资源');
    expect(wrapper.findAll('.resource-highlight').length).toBeGreaterThanOrEqual(2);

    const resetButton = wrapper.findAll('button').find((button) => button.text() === '重置筛选');
    expect(resetButton).toBeDefined();
    await resetButton?.trigger('click');
    await flushPromises();

    expect(wrapper.findAll('tbody tr')).toHaveLength(3);
    expect(wrapper.find('[data-testid="resource-count"]').text()).toBe('共 6 个资源');

    const typeSelect = wrapper
      .findAllComponents(LxSelect)
      .find((component) => component.props('label') === '资源类型');
    await typeSelect?.vm.$emit('update:modelValue', 'API');
    await flushPromises();
    expect(wrapper.find('[data-testid="resource-count"]').text()).toBe('符合 2 条 · 共 6 个资源');
  });

  it('creates a resource through the type-aware dialog and reloads the tree', async () => {
    const wrapper = mountView();
    await flushPromises();

    await wrapper
      .findAll('button')
      .find((button) => button.text() === '新建资源')
      ?.trigger('click');
    await flushPromises();

    expect(document.body.textContent).toContain('目录（DIR）');
    const setInput = (selector: string, value: string) => {
      const input = document.body.querySelector(selector) as HTMLInputElement;
      input.value = value;
      input.dispatchEvent(new Event('input', { bubbles: true }));
    };
    setInput('#resource-code', 'demo:archive');
    setInput('#resource-name', '演示目录');
    await flushPromises();

    const dialog = document.body.querySelector('.lx-dialog') as HTMLElement;
    findButton(dialog, '创建资源')?.click();
    await flushPromises();

    expect(createMenu).toHaveBeenCalledWith({
      parentId: '0',
      resourceType: 'DIR',
      scope: 'T',
      resourceCode: 'demo:archive',
      resourceName: '演示目录',
      sortNo: 0,
      visible: true,
    });
    expect(getMenuTree).toHaveBeenCalledTimes(2);
    expect(toasts.value.some((item) => item.message === '资源已创建')).toBe(true);
  });

  it('shows backend delete rejection inside the confirmation dialog', async () => {
    vi.mocked(deleteMenu).mockRejectedValueOnce(
      new Error('资源已被角色授权引用，请先回收授权再删除'),
    );
    const wrapper = mountView();
    await flushPromises();

    await wrapper.find('button[aria-label="展开 租户管理"]').trigger('click');
    await flushPromises();

    const buttonRow = findRow(wrapper, '新建租户');
    findButton(buttonRow!.element, '删除')?.click();
    await flushPromises();

    const dialog = document.body.querySelector('.lx-dialog') as HTMLElement;
    expect(dialog.textContent).toContain('删除资源');
    findButton(dialog, '删除')?.click();
    await flushPromises();

    expect(deleteMenu).toHaveBeenCalledWith('21', '0');
    expect(document.body.querySelector('.lx-dialog')).not.toBeNull();
    expect(document.body.textContent).toContain('资源已被角色授权引用，请先回收授权再删除');
  });
});
