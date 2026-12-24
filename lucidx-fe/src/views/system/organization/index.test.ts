import { createPinia } from 'pinia';
import { enableAutoUnmount, flushPromises, mount } from '@vue/test-utils';
import { afterEach, beforeAll, beforeEach, describe, expect, it, vi } from 'vitest';
import * as api from '@/api/organization';
import { vPerm } from '@/directives/permission';
import { useAuthStore } from '@/stores/auth';
import OrganizationUnitView from './components/OrganizationUnitView.vue';
import type { DirectoryKind } from './organizationModel';

vi.mock('@/api/organization', () => ({
  getOrganizationPage: vi.fn(),
  getPostPage: vi.fn(),
  getDepartmentTree: vi.fn(),
  getOrganizationOptions: vi.fn(),
  createOrganization: vi.fn(),
  updateOrganization: vi.fn(),
  deleteOrganization: vi.fn(),
  createDepartment: vi.fn(),
  updateDepartment: vi.fn(),
  deleteDepartment: vi.fn(),
  createPost: vi.fn(),
  updatePost: vi.fn(),
  deletePost: vi.fn(),
}));
enableAutoUnmount(afterEach);
beforeAll(() => {
  vi.stubGlobal(
    'ResizeObserver',
    vi.fn(() => ({ observe: vi.fn(), unobserve: vi.fn(), disconnect: vi.fn() })),
  );
  Element.prototype.scrollIntoView = vi.fn();
});
beforeEach(() => {
  vi.clearAllMocks();
  vi.mocked(api.getOrganizationPage).mockResolvedValue({
    records: [
      { id: '10', organizationCode: 'HQ', organizationName: '总部', sortNo: 0, status: 'ACTIVE' },
    ],
    total: '1',
    pageNum: 1,
    pageSize: 10,
  });
  vi.mocked(api.getOrganizationOptions).mockResolvedValue([
    { id: '10', organizationCode: 'HQ', organizationName: '总部', sortNo: 0, status: 'ACTIVE' },
  ]);
  vi.mocked(api.getPostPage).mockResolvedValue({
    records: [
      {
        id: '20',
        organizationId: '10',
        postCode: 'ENG',
        postName: '工程师',
        sortNo: 0,
        status: 'ACTIVE',
      },
    ],
    total: '1',
    pageNum: 1,
    pageSize: 10,
  });
  vi.mocked(api.getDepartmentTree).mockResolvedValue([
    {
      id: '1',
      organizationId: '10',
      parentId: '0',
      departmentCode: 'RD',
      departmentName: '研发',
      sortNo: 0,
      status: 'ACTIVE',
      children: [
        {
          id: '2',
          organizationId: '10',
          parentId: '1',
          departmentCode: 'QA',
          departmentName: '测试',
          sortNo: 0,
          status: 'ACTIVE',
          children: [],
        },
      ],
    },
  ]);
});

function render(kind: DirectoryKind, permissions?: string[]) {
  const pinia = createPinia();
  useAuthStore(pinia).profile = {
    userId: '31',
    username: 'admin',
    tenantId: '1',
    tenantCode: 'test',
    isolation: 'ROW',
    roles: [],
    sessionVersion: 0,
    permissions:
      permissions ??
      ['list', 'create', 'update', 'delete'].map((action) => `system:${kind}:${action}`),
  };
  return mount(OrganizationUnitView, {
    props: { kind },
    attachTo: document.body,
    global: { plugins: [pinia], directives: { perm: vPerm } },
  });
}

function button(text: string) {
  return [...document.querySelectorAll<HTMLButtonElement>('button')].find(
    (node) => node.textContent?.trim() === text,
  )!;
}

describe('A1 directory management', () => {
  it('renders organization and creates through typed API', async () => {
    const wrapper = render('organization');
    await flushPromises();
    expect(wrapper.text()).toContain('总部');
    await wrapper
      .findAll('button')
      .find((node) => node.text() === '新建组织')!
      .trigger('click');
    await flushPromises();
    const code = document.querySelector<HTMLInputElement>('[aria-label="组织编码"]')!;
    code.value = 'NEW';
    code.dispatchEvent(new Event('input', { bubbles: true }));
    const name = document.querySelector<HTMLInputElement>('[aria-label="组织名称"]')!;
    name.value = '新组织';
    name.dispatchEvent(new Event('input', { bubbles: true }));
    button('保存').click();
    await flushPromises();
    expect(api.createOrganization).toHaveBeenCalledWith({
      organizationCode: 'NEW',
      organizationName: '新组织',
      sortNo: 0,
    });
  });
  it('keeps delete errors visible and preserves the record', async () => {
    vi.mocked(api.deleteOrganization).mockRejectedValueOnce(new Error('存在引用：研发部门'));
    const wrapper = render('organization');
    await flushPromises();
    await wrapper
      .findAll('button')
      .find((node) => node.text() === '删除')!
      .trigger('click');
    await flushPromises();
    button('确认删除').click();
    await flushPromises();
    expect(document.body.textContent).toContain('存在引用：研发部门');
    expect(wrapper.text()).toContain('总部');
  });
  it('has no mutating actions when only list permission is available', async () => {
    const wrapper = render('organization', ['system:organization:list']);
    await flushPromises();
    expect(
      wrapper.findAll('button').some((node) => ['新建组织', '编辑', '删除'].includes(node.text())),
    ).toBe(false);
  });
  it('expands departments and preserves ancestors during search', async () => {
    const wrapper = render('department');
    await flushPromises();
    expect(wrapper.text()).toContain('研发');
    expect(wrapper.text()).toContain('测试');
    await wrapper
      .findAll('button')
      .find((node) => node.text() === '收起全部')!
      .trigger('click');
    expect(wrapper.find('tbody').text()).not.toContain('测试');
    await wrapper.find('[aria-label="部门关键字"]').setValue('测试');
    await wrapper
      .findAll('button')
      .find((node) => node.text() === '查询')!
      .trigger('click');
    await flushPromises();
    expect(wrapper.find('tbody').text()).toContain('研发');
    expect(wrapper.find('tbody').text()).toContain('测试');
  });
  it('defaults a new post to an active organization when the filter is empty', async () => {
    const wrapper = render('post');
    await flushPromises();
    await wrapper
      .findAll('button')
      .find((node) => node.text() === '新建岗位')!
      .trigger('click');
    await flushPromises();
    const code = document.querySelector<HTMLInputElement>('[aria-label="岗位编码"]')!;
    code.value = 'OPS';
    code.dispatchEvent(new Event('input', { bubbles: true }));
    const name = document.querySelector<HTMLInputElement>('[aria-label="岗位名称"]')!;
    name.value = '运维岗位';
    name.dispatchEvent(new Event('input', { bubbles: true }));
    button('保存').click();
    await flushPromises();
    expect(api.createPost).toHaveBeenCalledWith({
      organizationId: '10',
      postCode: 'OPS',
      postName: '运维岗位',
      sortNo: 0,
    });
  });
  it('renders post organization and shows loading failures with retry', async () => {
    const wrapper = render('post');
    await flushPromises();
    expect(wrapper.text()).toContain('工程师');
    expect(wrapper.find('tbody').text()).toContain('总部');
    vi.mocked(api.getPostPage).mockRejectedValueOnce(new Error('network'));
    await wrapper
      .findAll('button')
      .find((node) => node.text() === '查询')!
      .trigger('click');
    await flushPromises();
    expect(wrapper.find('[role="alert"]').text()).toContain('岗位加载失败');
  });

  it('组织列表读取失败时隐藏旧行，重试继续使用已提交条件', async () => {
    const wrapper = render('organization');
    await flushPromises();
    expect(wrapper.find('tbody').text()).toContain('总部');
    vi.mocked(api.getOrganizationPage).mockRejectedValueOnce(new Error('network'));
    await wrapper.find('[aria-label="组织关键字"]').setValue('失效');
    await wrapper
      .findAll('button')
      .find((node) => node.text() === '查询')!
      .trigger('click');
    await flushPromises();
    expect(wrapper.find('[role="alert"]').text()).toContain('加载失败');
    expect(wrapper.find('tbody').text()).not.toContain('总部');
    vi.mocked(api.getOrganizationPage).mockResolvedValueOnce({
      records: [],
      total: '0',
      pageNum: 1,
      pageSize: 10,
    });
    await wrapper.find('[role="alert"] button').trigger('click');
    await flushPromises();
    expect(vi.mocked(api.getOrganizationPage).mock.calls.at(-1)?.[0].filters).toMatchObject({
      keyword: '失效',
    });
  });

  it(' distinguishes a filtered empty result from an empty organization list', async () => {
    const wrapper = render('organization');
    await flushPromises();
    vi.mocked(api.getOrganizationPage).mockResolvedValueOnce({
      records: [],
      total: '0',
      pageNum: 1,
      pageSize: 10,
    });

    await wrapper.find('[aria-label="组织关键字"]').setValue('不存在');
    await wrapper
      .findAll('button')
      .find((node) => node.text() === '查询')!
      .trigger('click');
    await flushPromises();

    expect(wrapper.text()).toContain('没有匹配的组织');
  });
});
