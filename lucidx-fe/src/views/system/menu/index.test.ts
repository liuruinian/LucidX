import { createPinia } from 'pinia';
import { enableAutoUnmount, flushPromises, mount } from '@vue/test-utils';
import { afterEach, beforeAll, beforeEach, describe, expect, it, vi } from 'vitest';
import { createMenu, deleteMenu, getMenuTree, updateMenu } from '@/api/menu';
import LxSelect from '@/components/ui/LxSelect.vue';
import { toasts } from '@/composables/useToast';
import { vPerm } from '@/directives/permission';
import { useAuthStore } from '@/stores/auth';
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

function mountView() {
  return mount(MenuView, {
    attachTo: document.body,
    global: { plugins: [setupPinia()], directives: { perm: vPerm } },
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
    vi.clearAllMocks();
    vi.mocked(getMenuTree).mockResolvedValue(fixture());
    vi.mocked(createMenu).mockResolvedValue('99');
    vi.mocked(updateMenu).mockResolvedValue(undefined);
    vi.mocked(deleteMenu).mockResolvedValue(undefined);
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

    expect(deleteMenu).toHaveBeenCalledWith('21');
    expect(document.body.querySelector('.lx-dialog')).not.toBeNull();
    expect(document.body.textContent).toContain('资源已被角色授权引用，请先回收授权再删除');
  });
});
