import { createPinia } from 'pinia';
import { flushPromises, mount } from '@vue/test-utils';
import { createMemoryHistory, createRouter } from 'vue-router';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { getCsrf, getSession, login, startOidc } from '@/api/auth';
import { BffApiError } from '@/api/authClient';
import { getNavigation } from '@/api/menu';
import type { SessionResponse } from '@/types/auth';
import { assignLocation } from '@/utils/navigation';
import LoginView from './LoginView.vue';

vi.mock('@/api/auth', () => ({
  getCsrf: vi.fn(),
  getSession: vi.fn(),
  login: vi.fn(),
  logout: vi.fn(),
  refresh: vi.fn(),
  startOidc: vi.fn(),
}));
vi.mock('@/api/menu', () => ({
  getNavigation: vi.fn(),
}));
vi.mock('@/utils/navigation', () => ({
  assignLocation: vi.fn(),
}));

function sessionResponse(): SessionResponse {
  return {
    profile: {
      userId: '10001',
      username: 'admin',
      tenantId: '1',
      tenantCode: 'platform',
      isolation: 'ROW',
      permissions: ['system:tenant:list'],
      roles: ['ROLE_ADMIN'],
      sessionVersion: 0,
    },
    csrfToken: 'session-csrf',
    expiresIn: 1800,
  };
}

function createTestRouter() {
  return createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/login', name: 'login', component: LoginView },
      {
        path: '/',
        name: 'BasicLayout',
        component: { template: '<RouterView />' },
        children: [
          {
            path: 'workspace',
            name: 'workspace',
            component: { template: '<h1>工作台</h1>' },
          },
        ],
      },
    ],
  });
}

const samplePassword = 'Aa9!' + crypto.randomUUID().slice(0, 10);

describe('LoginView', () => {
  beforeEach(() => {
    window.localStorage.clear();
    window.sessionStorage.clear();
    document.documentElement.removeAttribute('data-theme');
    vi.clearAllMocks();
    vi.unstubAllEnvs();
    vi.unstubAllGlobals();
    vi.stubGlobal(
      'ResizeObserver',
      class {
        observe() {}

        unobserve() {}

        disconnect() {}
      },
    );
    vi.mocked(getCsrf).mockResolvedValue({ csrfToken: 'pre-auth-csrf' });
    vi.mocked(getSession).mockRejectedValue(new Error('unauthorized'));
    vi.mocked(login).mockResolvedValue(sessionResponse());
    vi.mocked(getNavigation).mockResolvedValue([]);
  });

  it('logs in through the BFF, loads navigation and redirects to the workspace', async () => {
    const router = createTestRouter();
    await router.push('/login');
    await router.isReady();

    const wrapper = mount(LoginView, {
      global: { plugins: [createPinia(), router] },
    });
    const inputs = wrapper.findAll('input');
    await inputs[0]?.setValue('platform');
    await inputs[1]?.setValue('admin');
    await inputs[2]?.setValue(samplePassword);
    await wrapper.get('form').trigger('submit');
    await flushPromises();

    expect(getCsrf).toHaveBeenCalledTimes(1);
    expect(login).toHaveBeenCalledWith(
      {
        tenantCode: 'platform',
        username: 'admin',
        password: samplePassword,
        rememberIdentity: false,
      },
      'pre-auth-csrf',
    );
    expect(getNavigation).toHaveBeenCalledTimes(1);
    expect(router.currentRoute.value.name).toBe('workspace');

    wrapper.unmount();
  });

  it('validates required fields and focuses the first invalid input', async () => {
    const router = createTestRouter();
    await router.push('/login');
    await router.isReady();
    const wrapper = mount(LoginView, {
      global: { plugins: [createPinia(), router] },
      attachTo: document.body,
    });
    const inputs = wrapper.findAll('input');
    await inputs[0]?.setValue('');
    await inputs[1]?.setValue('');
    await inputs[2]?.setValue('');
    await wrapper.get('form').trigger('submit');
    await flushPromises();

    expect(wrapper.get('#tenant-code-error').text()).toBe('请输入租户编码');
    expect(wrapper.get('#username-error').text()).toBe('请输入用户名');
    expect(wrapper.get('#password-error').text()).toBe('请输入密码');
    expect(login).not.toHaveBeenCalled();
    expect(document.activeElement?.id).toBe('tenant-code');

    wrapper.unmount();
  });

  it('does not show an empty password error until the first submit', async () => {
    const router = createTestRouter();
    await router.push('/login');
    const wrapper = mount(LoginView, { global: { plugins: [createPinia(), router] } });

    await wrapper.get('#password').trigger('blur');

    expect(wrapper.find('#password-error').exists()).toBe(false);

    await wrapper.get('form').trigger('submit');
    await flushPromises();

    expect(wrapper.get('#password-error').text()).toBe('请输入密码');

    wrapper.unmount();
  });

  it('remembers only tenant and username identifiers', async () => {
    const router = createTestRouter();
    await router.push('/login');
    const wrapper = mount(LoginView, { global: { plugins: [createPinia(), router] } });
    await wrapper.get('input[type="checkbox"]').setValue(true);
    await wrapper.get('#password').setValue(samplePassword);
    await wrapper.get('form').trigger('submit');
    await flushPromises();

    const stored = window.localStorage.getItem('lucidx-login-identity');
    expect(stored).toContain('platform');
    expect(stored).toContain('admin');
    expect(stored).not.toContain(samplePassword);
    expect(window.localStorage.getItem('lucidx-auth-session')).toBeNull();

    wrapper.unmount();
  });

  it('shows and hides the password', async () => {
    const router = createTestRouter();
    await router.push('/login');
    const wrapper = mount(LoginView, { global: { plugins: [createPinia(), router] } });

    expect(wrapper.get('#password').attributes('type')).toBe('password');
    await wrapper.get('button[aria-label="显示密码"]').trigger('click');
    expect(wrapper.get('#password').attributes('type')).toBe('text');
    await wrapper.get('button[aria-label="隐藏密码"]').trigger('click');
    expect(wrapper.get('#password').attributes('type')).toBe('password');

    wrapper.unmount();
  });

  it('shows a hint when Caps Lock is enabled', async () => {
    const router = createTestRouter();
    await router.push('/login');
    const wrapper = mount(LoginView, { global: { plugins: [createPinia(), router] } });
    const event = new KeyboardEvent('keydown', { key: 'a', bubbles: true });
    Object.defineProperty(event, 'getModifierState', {
      value: (key: string) => key === 'CapsLock',
    });

    wrapper.get('#password').element.dispatchEvent(event);
    await flushPromises();

    expect(wrapper.get('#caps-lock-hint').text()).toBe('Caps Lock 已开启');

    wrapper.unmount();
  });

  it('shows a cooldown and blocks resubmission after a 429 response', async () => {
    vi.mocked(login).mockRejectedValue(new BffApiError(429, '尝试过于频繁，请稍后重试', 429, 3));
    const router = createTestRouter();
    await router.push('/login');
    const wrapper = mount(LoginView, { global: { plugins: [createPinia(), router] } });
    await wrapper.get('#password').setValue(samplePassword);
    await wrapper.get('form').trigger('submit');
    await flushPromises();

    expect(wrapper.get('[role="alert"]').text()).toContain('尝试过于频繁');
    expect(wrapper.get('button[type="submit"]').text()).toContain('3s');
    expect(wrapper.get('button[type="submit"]').attributes('disabled')).toBeDefined();

    wrapper.unmount();
  });

  it('rejects an off-site redirect target', async () => {
    const router = createTestRouter();
    await router.push('/login?redirect=//evil.example');
    const wrapper = mount(LoginView, { global: { plugins: [createPinia(), router] } });
    await wrapper.get('#password').setValue(samplePassword);
    await wrapper.get('form').trigger('submit');
    await flushPromises();

    expect(router.currentRoute.value.name).toBe('workspace');

    wrapper.unmount();
  });

  it('hides the enterprise login entry unless OIDC is enabled', async () => {
    const router = createTestRouter();
    await router.push('/login');
    const wrapper = mount(LoginView, { global: { plugins: [createPinia(), router] } });

    expect(wrapper.find('button').exists()).toBe(true);
    expect(wrapper.text()).not.toContain('企业单点登录');

    wrapper.unmount();
  });

  it('starts enterprise OIDC login for the tenant and redirects to the upstream provider', async () => {
    vi.stubEnv('VITE_OIDC_ENABLED', 'true');
    vi.mocked(startOidc).mockResolvedValue('https://idp.example.com/authorize?state=s');
    const router = createTestRouter();
    await router.push('/login');
    const wrapper = mount(LoginView, { global: { plugins: [createPinia(), router] } });

    await wrapper.get('#tenant-code').setValue(' acme ');
    const oidcButton = wrapper
      .findAll('button')
      .find((button) => button.text().includes('企业单点登录'));
    expect(oidcButton).toBeDefined();
    await oidcButton!.trigger('click');
    await flushPromises();

    expect(startOidc).toHaveBeenCalledWith('acme');
    expect(assignLocation).toHaveBeenCalledWith('https://idp.example.com/authorize?state=s');
    expect(login).not.toHaveBeenCalled();

    wrapper.unmount();
  });

  it('validates the tenant before starting OIDC login', async () => {
    vi.stubEnv('VITE_OIDC_ENABLED', 'true');
    const router = createTestRouter();
    await router.push('/login');
    const wrapper = mount(LoginView, { global: { plugins: [createPinia(), router] } });
    await wrapper.get('#tenant-code').setValue('');

    const oidcButton = wrapper
      .findAll('button')
      .find((button) => button.text().includes('企业单点登录'));
    await oidcButton!.trigger('click');
    await flushPromises();

    expect(startOidc).not.toHaveBeenCalled();
    expect(wrapper.get('#tenant-code-error').text()).toBe('请输入租户编码');

    wrapper.unmount();
  });

  it('shows the OIDC start error and keeps the form usable', async () => {
    vi.stubEnv('VITE_OIDC_ENABLED', 'true');
    vi.mocked(startOidc).mockRejectedValue(
      new BffApiError(503, '企业身份服务暂不可用，请稍后重试', 503),
    );
    const router = createTestRouter();
    await router.push('/login');
    const wrapper = mount(LoginView, { global: { plugins: [createPinia(), router] } });

    const oidcButton = wrapper
      .findAll('button')
      .find((button) => button.text().includes('企业单点登录'));
    await oidcButton!.trigger('click');
    await flushPromises();

    expect(wrapper.get('[role="alert"]').text()).toContain('企业身份服务暂不可用');
    expect(wrapper.get('button[type="submit"]').attributes('disabled')).toBeUndefined();

    wrapper.unmount();
  });

  it('explains the OIDC callback failure on return to the login page', async () => {
    const router = createTestRouter();
    await router.push('/login?reason=oidc');
    const wrapper = mount(LoginView, { global: { plugins: [createPinia(), router] } });

    expect(wrapper.get('[role="alert"]').text()).toBe('企业登录失败，请检查账号绑定或重新登录');

    wrapper.unmount();
  });
});
