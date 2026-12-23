import { enableAutoUnmount, flushPromises, mount } from '@vue/test-utils';
import { afterEach, beforeAll, beforeEach, describe, expect, it, vi } from 'vitest';
import * as api from '@/api/organization';
import UserMembershipDialog from './UserMembershipDialog.vue';

vi.mock('@/api/organization', () => ({
  getMembershipDirectory: vi.fn(),
  getUserMembership: vi.fn(),
  replaceUserMembership: vi.fn(),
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
  vi.mocked(api.getMembershipDirectory).mockResolvedValue({
    organizations: [
      { id: '10', organizationCode: 'HQ', organizationName: '总部', sortNo: 0, status: 'ACTIVE' },
    ],
    departments: [
      {
        id: '1',
        organizationId: '10',
        parentId: '0',
        departmentCode: 'RD',
        departmentName: '研发',
        sortNo: 0,
        status: 'ACTIVE',
        children: [],
      },
    ],
    posts: [
      {
        id: '2',
        organizationId: '10',
        postCode: 'ENG',
        postName: '工程师',
        sortNo: 0,
        status: 'ACTIVE',
      },
    ],
  });
  vi.mocked(api.getUserMembership).mockResolvedValue({
    primaryDepartmentId: null,
    departmentIds: [],
    postIds: [],
  });
  vi.mocked(api.replaceUserMembership).mockResolvedValue({} as never);
});

async function render() {
  const wrapper = mount(UserMembershipDialog, {
    props: { open: false, user: { id: '31', username: 'alice', status: 'ACTIVE' } },
    attachTo: document.body,
  });
  await wrapper.setProps({ open: true });
  await flushPromises();
  return wrapper;
}

function checkboxes() {
  return [...document.querySelectorAll<HTMLInputElement>('input[type="checkbox"]')];
}

function save() {
  [...document.querySelectorAll<HTMLButtonElement>('button')]
    .find((node) => node.textContent?.trim() === '保存归属')!
    .click();
}

describe('user membership dialog', () => {
  it('blocks saves without changes', async () => {
    await render();
    const saveButton = [...document.querySelectorAll<HTMLButtonElement>('button')].find(
      (node) => node.textContent?.trim() === '保存归属',
    )!;
    expect(saveButton.disabled).toBe(true);
  });

  it('does not silently discard assignments missing from the returned directory', async () => {
    vi.mocked(api.getUserMembership).mockResolvedValue({
      primaryDepartmentId: '1',
      departmentIds: ['1'],
      postIds: ['999'],
    });
    await render();
    expect(document.querySelector('[role="alert"]')?.textContent).toContain('目录');
    save();
    await flushPromises();
    expect(api.replaceUserMembership).not.toHaveBeenCalled();
  });
  it('selects a primary department and post without sending tenant or roles', async () => {
    const wrapper = await render();
    checkboxes()[1]!.click();
    await flushPromises();
    const post = checkboxes().find((node) => node.value === '2')!;
    post.click();
    await flushPromises();
    save();
    await flushPromises();
    expect(api.replaceUserMembership).toHaveBeenCalledWith('31', {
      primaryDepartmentId: '1',
      departmentIds: ['1'],
      postIds: ['2'],
    });
    expect(wrapper.emitted('saved')).toHaveLength(1);
  });
  it('supports clearing memberships while preserving an empty primary', async () => {
    vi.mocked(api.getUserMembership).mockResolvedValue({
      primaryDepartmentId: '1',
      departmentIds: ['1'],
      postIds: ['2'],
    });
    await render();
    checkboxes()[1]!.click();
    await flushPromises();
    save();
    await flushPromises();
    expect(api.replaceUserMembership).toHaveBeenCalledWith('31', {
      primaryDepartmentId: null,
      departmentIds: [],
      postIds: [],
    });
  });
  it('shows backend errors and keeps the dialog open', async () => {
    vi.mocked(api.replaceUserMembership).mockRejectedValueOnce(new Error('部门已停用'));
    await render();
    checkboxes()[1]!.click();
    await flushPromises();
    save();
    await flushPromises();
    expect(document.body.textContent).toContain('部门已停用');
    expect(document.querySelector('[role="dialog"]')).not.toBeNull();
  });
  it('does not allow saving when loading failed', async () => {
    vi.mocked(api.getUserMembership).mockRejectedValueOnce(new Error('network'));
    await render();
    expect(document.body.textContent).toContain('network');
    const saveButton = [...document.querySelectorAll<HTMLButtonElement>('button')].find(
      (node) => node.textContent?.trim() === '保存归属',
    )!;
    expect(saveButton.disabled).toBe(true);
  });
});
