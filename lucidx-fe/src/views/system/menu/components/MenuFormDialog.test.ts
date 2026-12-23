import { enableAutoUnmount, flushPromises, mount } from '@vue/test-utils';
import { afterEach, beforeAll, describe, expect, it, vi } from 'vitest';
import type { Resource } from '@/types/system';
import LxSelect from '@/components/ui/LxSelect.vue';
import MenuFormDialog from './MenuFormDialog.vue';

enableAutoUnmount(afterEach);

beforeAll(() => {
  vi.stubGlobal(
    'ResizeObserver',
    vi.fn(() => ({ observe: vi.fn(), unobserve: vi.fn(), disconnect: vi.fn() })),
  );
  Element.prototype.scrollIntoView = vi.fn();
});

const parentOptions = [
  { value: '0', label: '根节点', kind: 'ROOT' as const },
  { value: '1', label: '系统管理', kind: 'DIR' as const, scope: 'T' as const },
  { value: '2', label: '系统管理 / 租户管理', kind: 'MENU' as const, scope: 'P' as const },
  { value: '3', label: '系统管理 / 用户管理', kind: 'MENU' as const, scope: 'T' as const },
];

const menuResource: Resource = {
  id: '2',
  parentId: '1',
  resourceType: 'MENU',
  scope: 'P',
  resourceCode: 'system:tenant:list',
  resourceName: '租户管理',
  perms: 'system:tenant:list',
  routePath: '/system/tenant',
  component: 'system/tenant/index',
  icon: 'building',
  sortNo: 10,
  visible: true,
  status: 'ACTIVE',
};

function findSelect(wrapper: ReturnType<typeof mount>, label: string) {
  return wrapper
    .findAllComponents(LxSelect)
    .find((component) => component.props('label') === label);
}

function query(selector: string) {
  return document.body.querySelector(selector) as HTMLElement | null;
}

function bodyText() {
  return document.body.textContent ?? '';
}

async function fill(selector: string, value: string) {
  const input = query(selector) as HTMLInputElement;
  input.value = value;
  input.dispatchEvent(new Event('input', { bubbles: true }));
  await flushPromises();
}

function clickButton(text: string) {
  const button = [...document.body.querySelectorAll('button')].find(
    (item) => item.textContent?.trim() === text,
  ) as HTMLButtonElement | undefined;
  button?.click();
}

describe('MenuFormDialog', () => {
  it('uses the same child type and scope for row actions and manual parent changes', async () => {
    const wrapper = mount(MenuFormDialog, {
      attachTo: document.body,
      props: { open: true, mode: 'create', initialParentId: '2', parentOptions },
    });
    await flushPromises();
    const options = (label: string) =>
      findSelect(wrapper, label)!
        .props('options')
        .map((o: { value: string }) => o.value);
    expect(query('#resource-scope')?.textContent).toContain('平台专属');
    expect(options('资源类型')).toEqual(['BUTTON', 'API']);
    expect(options('资源范围')).toEqual(['P']);
    await fill('#resource-name', '新建测试');
    await fill('#resource-code', 'system:test:create');
    await fill('#resource-perms', 'system:test:create');
    clickButton('创建资源');
    expect(wrapper.emitted('submit')?.at(-1)?.[0]).toMatchObject({
      parentId: '2',
      resourceType: 'BUTTON',
      scope: 'P',
    });
    await findSelect(wrapper, '父节点')!.vm.$emit('update:modelValue', '0');
    await flushPromises();
    expect(options('资源类型')).toEqual(['DIR', 'MENU']);
    expect(query('#resource-type')?.textContent).toContain('目录');
    expect(query('#resource-perms')).toBeNull();
    await findSelect(wrapper, '父节点')!.vm.$emit('update:modelValue', '1');
    await flushPromises();
    expect(query('#resource-type')?.textContent).toContain('菜单');
    expect(options('资源范围')).toEqual(['T', 'P']);
    await findSelect(wrapper, '父节点')!.vm.$emit('update:modelValue', '2');
    await flushPromises();
    expect(query('#resource-type')?.textContent).toContain('按钮');
    expect(query('#resource-scope')?.textContent).toContain('平台专属');
    expect(query('#resource-component')).toBeNull();
    expect((query('#resource-name') as HTMLInputElement).value).toBe('新建测试');
  });

  it('keeps hidden permission-only menus editable and requires a target once visible', async () => {
    const initial = { ...menuResource, visible: false, component: undefined, routePath: undefined };
    const wrapper = mount(MenuFormDialog, {
      attachTo: document.body,
      props: { open: true, mode: 'edit', initial, parentOptions },
    });
    await flushPromises();
    await fill('#resource-name', '内部授权');
    clickButton('保存修改');
    expect(wrapper.emitted('submit')?.at(-1)?.[0]).toMatchObject({
      id: '2',
      visible: false,
      resourceName: '内部授权',
    });
    query('[role="switch"]')!.click();
    await flushPromises();
    clickButton('保存修改');
    await flushPromises();
    expect(wrapper.emitted('submit')).toHaveLength(1);
    expect(document.activeElement?.id).toBe('resource-route');
    expect(query('#resource-component-error')).not.toBeNull();
  });

  it('focuses the first invalid field and retains unrelated errors during type changes', async () => {
    const wrapper = mount(MenuFormDialog, {
      attachTo: document.body,
      props: { open: true, mode: 'create', parentOptions },
    });
    await flushPromises();
    clickButton('创建资源');
    await flushPromises();
    expect(document.activeElement?.id).toBe('resource-name');
    await findSelect(wrapper, '资源类型')!.vm.$emit('update:modelValue', 'MENU');
    await flushPromises();
    expect(query('#resource-code-error')).not.toBeNull();
    expect(query('#resource-name-error')).not.toBeNull();
  });

  it('switches fields by type and emits a type-specific create payload', async () => {
    document.body.innerHTML = '';
    const wrapper = mount(MenuFormDialog, {
      attachTo: document.body,
      props: {
        open: true,
        mode: 'create',
        initialParentId: '1',
        parentOptions,
      },
    });
    await flushPromises();

    expect(query('#resource-route')).not.toBeNull();
    expect(query('#resource-component')).not.toBeNull();
    expect(query('#resource-method')).toBeNull();

    await findSelect(wrapper, '父节点')!.vm.$emit('update:modelValue', '3');
    await flushPromises();
    const typeSelect = findSelect(wrapper, '资源类型');
    await typeSelect?.vm.$emit('update:modelValue', 'API');
    await flushPromises();

    expect(query('#resource-route')).toBeNull();
    expect(query('#resource-component')).toBeNull();
    expect(query('#resource-method')).not.toBeNull();

    await fill('#resource-name', '用户分页');
    await fill('#resource-code', 'system:user:api:page');
    await fill('#resource-perms', 'system:user:list');
    await fill('#resource-pattern', '/system/user/page');
    await findSelect(wrapper, 'HTTP 方法')?.vm.$emit('update:modelValue', 'GET');
    await flushPromises();

    clickButton('创建资源');
    await flushPromises();

    expect(wrapper.emitted('submit')?.at(-1)).toEqual([
      {
        parentId: '3',
        resourceType: 'API',
        scope: 'T',
        resourceCode: 'system:user:api:page',
        resourceName: '用户分页',
        sortNo: 0,
        visible: true,
        perms: 'system:user:list',
        httpMethod: 'GET',
        apiPattern: '/system/user/page',
      },
    ]);
  });

  it('blocks submit and renders field errors when required fields are missing', async () => {
    document.body.innerHTML = '';
    const wrapper = mount(MenuFormDialog, {
      attachTo: document.body,
      props: {
        open: true,
        mode: 'create',
        initialParentId: '0',
        parentOptions,
      },
    });
    await flushPromises();

    clickButton('创建资源');
    await flushPromises();

    expect(wrapper.emitted('submit')).toBeUndefined();
    expect(bodyText()).toContain('请输入资源编码');
    expect(bodyText()).toContain('请输入资源名称');
  });

  it('shows immutable summary and emits update payload in edit mode', async () => {
    document.body.innerHTML = '';
    const wrapper = mount(MenuFormDialog, {
      attachTo: document.body,
      props: {
        open: true,
        mode: 'edit',
        initial: menuResource,
        parentOptions,
        parentPath: '系统管理',
      },
    });
    await flushPromises();

    expect(bodyText()).toContain('system:tenant:list');
    expect(bodyText()).toContain('资源编码、类型、范围与父节点创建后不可修改');
    expect(query('#resource-code')).toBeNull();
    expect(query('#resource-component')).not.toBeNull();

    await fill('#resource-name', '租户管理（改）');
    clickButton('保存修改');
    await flushPromises();

    expect(wrapper.emitted('submit')?.at(-1)).toEqual([
      {
        id: '2',
        resourceName: '租户管理（改）',
        sortNo: 10,
        visible: true,
        status: 'ACTIVE',
        perms: 'system:tenant:list',
        routePath: '/system/tenant',
        component: 'system/tenant/index',
        icon: 'building',
      },
    ]);
  });

  it('renders server error banner', async () => {
    document.body.innerHTML = '';
    mount(MenuFormDialog, {
      attachTo: document.body,
      props: {
        open: true,
        mode: 'create',
        parentOptions,
        serverError: '资源编码已存在: system:tenant:list',
      },
    });
    await flushPromises();

    expect(query('[role="alert"]')?.textContent).toContain('资源编码已存在');
  });
});
