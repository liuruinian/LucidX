import { enableAutoUnmount, flushPromises, mount } from '@vue/test-utils';
import { afterEach, beforeAll, beforeEach, describe, expect, it, vi } from 'vitest';
import * as api from '@/api/user';
import UserFormDialog from './UserFormDialog.vue';
import type { User } from '@/types/system';

vi.mock('@/api/user', () => ({
  getUser: vi.fn(),
  getUserFieldPolicy: vi.fn(),
  updateUser: vi.fn(),
  createUser: vi.fn(),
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
  vi.mocked(api.getUser).mockResolvedValue({
    id: '31',
    username: 'fixture',
    nickname: '原昵称',
    status: 'ACTIVE',
    email: 'p***@***',
    fieldAccess: {
      email: { read: 'MASKED', writable: false },
      mobile: { read: 'HIDDEN', writable: false },
    },
  });
  vi.mocked(api.getUserFieldPolicy).mockResolvedValue({
    email: { read: 'HIDDEN', writable: false },
    mobile: { read: 'HIDDEN', writable: false },
  });
  vi.mocked(api.updateUser).mockResolvedValue({} as never);
  vi.mocked(api.createUser).mockResolvedValue({} as never);
});

async function render(
  user: User | undefined = { id: '31', username: 'fixture', status: 'ACTIVE' },
) {
  const wrapper = mount(UserFormDialog, { props: { open: false, user }, attachTo: document.body });
  await wrapper.setProps({ open: true });
  await flushPromises();
  return wrapper;
}

function input(label: string) {
  return [...document.querySelectorAll<HTMLLabelElement>('label')]
    .find((node) => node.textContent?.trim().startsWith(label))
    ?.querySelector<HTMLInputElement>('input');
}

function edit(element: HTMLInputElement, value: string) {
  element.value = value;
  element.dispatchEvent(new Event('input', { bubbles: true }));
}

function save() {
  [...document.querySelectorAll<HTMLButtonElement>('button')]
    .find((node) => node.textContent?.trim() === '保存')!
    .click();
}

const samplePassword = 'Aa9!' + crypto.randomUUID().slice(0, 10);

describe('用户字段保护表单', () => {
  it('新建时清理用户名与昵称首尾空格，口令原样提交', async () => {
    const wrapper = mount(UserFormDialog, { props: { open: false }, attachTo: document.body });
    await wrapper.setProps({ open: true });
    await flushPromises();
    edit(input('用户名')!, '  trimmed  ');
    edit(input('昵称')!, '  用户  ');
    const secretValue = ' ' + samplePassword + ' ';
    edit(input('密码')!, secretValue);
    save();
    await flushPromises();
    expect(api.createUser).toHaveBeenCalledWith({
      username: 'trimmed',
      nickname: '用户',
      password: secretValue,
    });
  });

  it('脱敏可写字段输入后撤回不能清空旧值，清除需要显式选择', async () => {
    vi.mocked(api.getUser).mockResolvedValue({
      id: '31',
      username: 'fixture',
      status: 'ACTIVE',
      email: 'p***@***',
      fieldAccess: { email: { read: 'MASKED', writable: true } },
    });
    await render();
    const field = input('邮箱')!;
    expect(field.value).toBe('');
    edit(field, 'replacement@example.org');
    edit(field, '');
    save();
    await flushPromises();
    expect(vi.mocked(api.updateUser).mock.calls[0][0]).not.toHaveProperty('email');
  });

  it('明确勾选清除后才提交不可见的可写字段为空', async () => {
    vi.mocked(api.getUser).mockResolvedValue({
      id: '31',
      username: 'fixture',
      status: 'ACTIVE',
      fieldAccess: { mobile: { read: 'HIDDEN', writable: true } },
    });
    await render();
    const clear = document.querySelector<HTMLInputElement>('.clear-field input')!;
    clear.click();
    await flushPromises();
    expect(input('手机号')!.disabled).toBe(true);
    save();
    await flushPromises();
    expect(api.updateUser).toHaveBeenCalledWith(
      expect.objectContaining({ id: '31', mobile: null }),
    );
  });

  it('加载到其他用户的详情时阻止提交', async () => {
    vi.mocked(api.getUser).mockResolvedValue({
      id: '32',
      username: 'other',
      nickname: '别的用户',
      status: 'ACTIVE',
    });
    await render();
    expect(document.querySelector('[role="alert"]')).not.toBeNull();
    expect(input('昵称')).toBeUndefined();
    save();
    await flushPromises();
    expect(api.updateUser).not.toHaveBeenCalled();
  });

  it('邮箱格式与字段长度不合法时阻止写入', async () => {
    vi.mocked(api.getUser).mockResolvedValue({
      id: '31',
      username: 'fixture',
      status: 'ACTIVE',
      fieldAccess: {
        email: { read: 'RAW', writable: true },
        mobile: { read: 'RAW', writable: true },
      },
    });
    await render();
    edit(input('邮箱')!, 'bad address');
    edit(input('手机号')!, '1'.repeat(33));
    save();
    await flushPromises();
    expect(api.updateUser).not.toHaveBeenCalled();
    expect(input('邮箱')!.getAttribute('aria-invalid')).toBe('true');
    expect(input('手机号')!.getAttribute('aria-invalid')).toBe('true');
    expect(document.activeElement).toBe(input('邮箱'));
  });

  it('脱敏只读字段不回传，不可见字段没有输入框', async () => {
    await render();
    expect(input('邮箱')!.disabled).toBe(true);
    expect(input('邮箱')!.value).toBe('p***@***');
    expect(input('手机号')).toBeUndefined();
    edit(input('昵称')!, '新昵称');
    save();
    await flushPromises();
    expect(api.updateUser).toHaveBeenCalledWith({ id: '31', nickname: '新昵称', status: 'ACTIVE' });
  });
  it('仅修改允许字段，显式清空作为 null 提交', async () => {
    vi.mocked(api.getUser).mockResolvedValue({
      id: '31',
      username: 'fixture',
      nickname: '原昵称',
      status: 'ACTIVE',
      email: 'private@example.org',
      fieldAccess: {
        email: { read: 'RAW', writable: true },
        mobile: { read: 'HIDDEN', writable: false },
      },
    });
    await render();
    edit(input('邮箱')!, '');
    save();
    await flushPromises();
    expect(api.updateUser).toHaveBeenCalledWith({
      id: '31',
      nickname: '原昵称',
      status: 'ACTIVE',
      email: null,
    });
  });
  it('新建默认隐藏，不提交空的敏感字段', async () => {
    const wrapper = mount(UserFormDialog, { props: { open: false }, attachTo: document.body });
    await wrapper.setProps({ open: true });
    await flushPromises();
    expect(input('邮箱')).toBeUndefined();
    edit(input('用户名')!, 'fixture-new');
    edit(input('密码')!, samplePassword);
    save();
    await flushPromises();
    expect(api.createUser).toHaveBeenCalledWith({
      username: 'fixture-new',
      password: samplePassword,
      nickname: '',
    });
    expect(api.getUserFieldPolicy).toHaveBeenCalledWith('system:user:create');
  });
  it('权限加载失败禁止保存，重试后恢复', async () => {
    vi.mocked(api.getUser).mockRejectedValueOnce(new Error('字段权限读取失败'));
    const wrapper = await render();
    expect(document.querySelector('[role="alert"]')?.textContent).toContain('字段权限读取失败');
    expect(
      [...document.querySelectorAll<HTMLButtonElement>('button')].find(
        (node) => node.textContent?.trim() === '保存',
      )!.disabled,
    ).toBe(true);
    [...document.querySelectorAll<HTMLButtonElement>('button')]
      .find((node) => node.textContent?.trim() === '重试')!
      .click();
    await flushPromises();
    expect(input('昵称')).toBeDefined();
    expect(wrapper.emitted('saved')).toBeUndefined();
  });
  it('缺少策略时不会把旧接口原文值作为可编辑字段', async () => {
    vi.mocked(api.getUser).mockResolvedValue({
      id: '31',
      username: 'fixture',
      status: 'ACTIVE',
      email: 'private@example.org',
    });
    await render();
    expect(input('邮箱')).toBeUndefined();
    expect(document.querySelector('[role="dialog"]')?.textContent).not.toContain(
      'private@example.org',
    );
  });
});
