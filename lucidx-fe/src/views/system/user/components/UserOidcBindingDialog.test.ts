import { DOMWrapper, enableAutoUnmount, flushPromises, mount } from '@vue/test-utils';
import { afterEach, beforeAll, beforeEach, describe, expect, it, vi } from 'vitest';
import * as api from '@/api/user';
import UserOidcBindingDialog from './UserOidcBindingDialog.vue';

vi.mock('@/api/user', () => ({
  getUserOidcBindings: vi.fn(),
  bindUserOidc: vi.fn(),
  unbindUserOidc: vi.fn(),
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
  vi.mocked(api.getUserOidcBindings).mockResolvedValue([]);
  vi.mocked(api.bindUserOidc).mockResolvedValue(undefined);
  vi.mocked(api.unbindUserOidc).mockResolvedValue(undefined);
});

async function render() {
  const wrapper = mount(UserOidcBindingDialog, {
    props: { open: false, user: { id: '31', username: 'alice', status: 'ACTIVE' } },
    attachTo: document.body,
  });
  await wrapper.setProps({ open: true });
  await flushPromises();
  return wrapper;
}

function findButton(text: string) {
  return [...document.querySelectorAll<HTMLButtonElement>('button')].find(
    (node) => node.textContent?.trim() === text,
  );
}

function input(selector: string) {
  return new DOMWrapper(document.querySelector<HTMLInputElement>(selector)!);
}

describe('user OIDC binding dialog', () => {
  it('loads and renders explicit issuer and subject bindings for the user', async () => {
    vi.mocked(api.getUserOidcBindings).mockResolvedValue([
      { issuer: 'https://idp.example.com', subject: 'sub-1', createdAt: '2026-12-18T10:00:00Z' },
    ]);
    await render();

    expect(api.getUserOidcBindings).toHaveBeenCalledWith('31');
    expect(document.body.textContent).toContain('https://idp.example.com');
    expect(document.body.textContent).toContain('sub-1');
  });

  it('binds a trimmed issuer and subject, then reloads and notifies the list', async () => {
    const wrapper = await render();
    await input('#oidc-issuer').setValue(' https://idp.example.com ');
    await input('#oidc-subject').setValue(' sub-1 ');

    findButton('绑定企业身份')!.click();
    await flushPromises();

    expect(api.bindUserOidc).toHaveBeenCalledWith('31', {
      issuer: 'https://idp.example.com',
      subject: 'sub-1',
    });
    expect(api.getUserOidcBindings).toHaveBeenCalledTimes(2);
    expect(wrapper.emitted('saved')).toHaveLength(1);
    expect(document.querySelector<HTMLInputElement>('#oidc-issuer')!.value).toBe('');
  });

  it('rejects insecure or malformed issuer and empty subject before calling the API', async () => {
    await render();
    await input('#oidc-issuer').setValue('http://idp.example.com');
    await input('#oidc-subject').setValue('sub-1');
    findButton('绑定企业身份')!.click();
    await flushPromises();

    expect(document.body.textContent).toContain('受控 HTTPS 地址');
    expect(api.bindUserOidc).not.toHaveBeenCalled();

    await input('#oidc-issuer').setValue('https://idp.example.com?x=1');
    findButton('绑定企业身份')!.click();
    await flushPromises();
    expect(document.body.textContent).toContain('查询参数或片段');

    await input('#oidc-issuer').setValue('https://idp.example.com');
    await input('#oidc-subject').setValue('   ');
    findButton('绑定企业身份')!.click();
    await flushPromises();
    expect(document.body.textContent).toContain('请输入 subject');
    expect(api.bindUserOidc).not.toHaveBeenCalled();
  });

  it('unbinds an exact issuer and subject pair', async () => {
    vi.mocked(api.getUserOidcBindings).mockResolvedValue([
      { issuer: 'https://idp.example.com', subject: 'sub-1' },
    ]);
    const wrapper = await render();

    findButton('解绑')!.click();
    await flushPromises();
    expect(api.unbindUserOidc).not.toHaveBeenCalled();
    findButton('确认解绑')!.click();
    await flushPromises();

    expect(api.unbindUserOidc).toHaveBeenCalledWith('31', 'https://idp.example.com', 'sub-1');
    expect(api.getUserOidcBindings).toHaveBeenCalledTimes(2);
    expect(wrapper.emitted('saved')).toHaveLength(1);
  });

  it('shows backend errors and keeps the dialog open', async () => {
    vi.mocked(api.bindUserOidc).mockRejectedValueOnce(
      new Error('该企业身份已绑定本租户用户，请先解绑原绑定'),
    );
    const wrapper = await render();
    await input('#oidc-issuer').setValue('https://idp.example.com');
    await input('#oidc-subject').setValue('sub-1');

    findButton('绑定企业身份')!.click();
    await flushPromises();

    expect(document.body.textContent).toContain('该企业身份已绑定本租户用户');
    expect(document.querySelector('[role="alert"]')).not.toBeNull();
    expect(wrapper.emitted('saved')).toBeUndefined();
  });

  it('shows load errors and does not allow binding until loaded', async () => {
    vi.mocked(api.getUserOidcBindings).mockRejectedValueOnce(new Error('network'));
    await render();

    expect(document.body.textContent).toContain('network');
    expect(findButton('绑定企业身份')).toBeUndefined();
    expect(api.bindUserOidc).not.toHaveBeenCalled();
    findButton('重试')!.click();
    await flushPromises();
    expect(findButton('绑定企业身份')).toBeDefined();
  });
});
