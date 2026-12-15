import { createPinia } from 'pinia';
import { flushPromises, mount } from '@vue/test-utils';
import { createMemoryHistory, createRouter } from 'vue-router';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { login } from '@/api/auth';
import { getNavigation } from '@/api/resource';
import LoginView from './LoginView.vue';

vi.mock('@/api/auth', () => ({
  login: vi.fn(),
  logout: vi.fn(),
  refresh: vi.fn(),
}));
vi.mock('@/api/resource', () => ({
  getNavigation: vi.fn(),
}));

function createToken() {
  const header = btoa(JSON.stringify({ alg: 'RS256', typ: 'JWT' }));
  const payload = btoa(
    JSON.stringify({
      sub: '10001',
      tenant_id: '1',
      tenant_code: 'platform',
      isolation: 'ROW',
      permissions: ['system:tenant:list'],
      roles: ['ROLE_ADMIN'],
      tsv: 0,
      exp: Math.floor(Date.now() / 1000) + 3600,
    }),
  );
  return `${header}.${payload}.signature`;
}

describe('LoginView', () => {
  beforeEach(() => {
    window.localStorage.clear();
    window.sessionStorage.clear();
    vi.clearAllMocks();
    vi.mocked(login).mockResolvedValue({
      access_token: createToken(),
      refresh_token: 'refresh-token',
      token_type: 'Bearer',
      expires_in: 7200,
    });
    vi.mocked(getNavigation).mockResolvedValue([]);
  });

  it('logs in, loads navigation and redirects to the workspace', async () => {
    const router = createRouter({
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
    await router.push('/login');
    await router.isReady();

    const wrapper = mount(LoginView, {
      global: { plugins: [createPinia(), router] },
    });
    const inputs = wrapper.findAll('input');
    await inputs[0]?.setValue('platform');
    await inputs[1]?.setValue('admin');
    await inputs[2]?.setValue('secret');
    await wrapper.get('form').trigger('submit');
    await flushPromises();

    expect(login).toHaveBeenCalledWith({
      tenantCode: 'platform',
      username: 'admin',
      password: 'secret',
    });
    expect(getNavigation).toHaveBeenCalledTimes(1);
    expect(router.currentRoute.value.name).toBe('workspace');

    wrapper.unmount();
  });
});
