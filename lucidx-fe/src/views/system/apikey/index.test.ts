import { createPinia } from 'pinia';
import { enableAutoUnmount, flushPromises, mount } from '@vue/test-utils';
import { afterEach, beforeAll, beforeEach, describe, expect, it, vi } from 'vitest';
import { createMemoryHistory, createRouter } from 'vue-router';
import { createApiKey, getApiKeyPage, getOpenApiRoutePage, syncOpenApiRoutes } from '@/api/apikey';
import { vPerm } from '@/directives/permission';
import { useAuthStore } from '@/stores/auth';
import ApiKeyView from './index.vue';

vi.mock('@/api/apikey', () => ({
  bindApiKey: vi.fn(),
  changeApiKeyStatus: vi.fn(),
  createApiKey: vi.fn(),
  createOpenApiRoute: vi.fn(),
  debugApiKeyRequest: vi.fn(),
  deleteApiKey: vi.fn(),
  deleteOpenApiRoute: vi.fn(),
  getApiKeyAuthorization: vi.fn(),
  getApiKeyCredential: vi.fn(),
  getApiKeyPage: vi.fn(),
  getBindableUsers: vi.fn(),
  getOpenApiRoutePage: vi.fn(),
  rotateApiKeySecret: vi.fn(),
  saveApiKeyAuthorization: vi.fn(),
  syncApiKey: vi.fn(),
  syncOpenApiRoutes: vi.fn(),
  unbindApiKey: vi.fn(),
  updateApiKey: vi.fn(),
  updateOpenApiRoute: vi.fn(),
}));

enableAutoUnmount(afterEach);

beforeAll(() => {
  vi.stubGlobal(
    'ResizeObserver',
    vi.fn(() => ({ observe: vi.fn(), unobserve: vi.fn(), disconnect: vi.fn() })),
  );
  Element.prototype.scrollIntoView = vi.fn();
});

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

async function setupPlugins() {
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [{ path: '/system/apikey', name: 'system:apikey', component: { template: '<div />' } }],
  });
  await router.push('/system/apikey');
  await router.isReady();
  return [setupPinia(), router];
}

const sampleApiKey = 'Aa9!' + crypto.randomUUID().slice(0, 10);

describe('ApiKeyView', () => {
  beforeEach(() => {
    document.body.innerHTML = '';
    vi.clearAllMocks();
    vi.mocked(getApiKeyPage).mockResolvedValue({
      records: [
        {
          id: '100',
          tenantId: '1',
          tenantCode: 'platform',
          customerCode: 'C001',
          customerName: '客户 A',
          appKey: 'ak_demo_key',
          bindStatus: 0,
          status: 1,
          syncStatus: 'SYNCED',
          authorizedRouteCount: 0,
          version: '0',
          updatedAt: '2026-12-15T10:00:00+08:00',
        },
      ],
      total: '1',
      pageNum: 1,
      pageSize: 10,
    });
    vi.mocked(createApiKey).mockResolvedValue({
      id: '101',
      appKey: 'ak_new_key',
      secret: sampleApiKey,
      message: 'Secret 仅展示一次',
    });
    vi.mocked(getOpenApiRoutePage).mockResolvedValue({
      records: [
        {
          id: '10',
          routeKey: 'user_page',
          routeName: '用户分页',
          module: 'system',
          httpMethod: 'GET',
          uri: '/system/user/page',
          hosts: [],
          upstreamNodes: [{ host: 'demo-app', port: 5678, weight: 1 }],
          aclEnabled: true,
          status: 'ACTIVE',
          syncStatus: 'PENDING',
          version: '0',
        },
      ],
      total: '1',
      pageNum: 1,
      pageSize: 10,
    });
    vi.mocked(syncOpenApiRoutes).mockResolvedValue({
      total: 1,
      createdCount: 1,
      updatedCount: 0,
      disabledCount: 0,
      deletedCount: 0,
      failedCount: 0,
      cleanup: false,
      errors: [],
    });
  });

  it('renders key list and creates a key showing secret once', async () => {
    const wrapper = mount(ApiKeyView, {
      attachTo: document.body,
      global: { plugins: await setupPlugins(), directives: { perm: vPerm } },
    });
    await flushPromises();

    expect(wrapper.text()).toContain('客户 A');
    expect(wrapper.text()).toContain('ak_demo_key');

    const createButton = wrapper
      .findAll('button')
      .find((button) => button.text() === '新建 API Key');
    await createButton?.trigger('click');
    await flushPromises();

    const dialog = document.body.querySelector('.lx-dialog') as HTMLElement;
    const inputs = dialog.querySelectorAll('input');
    const codeInput = inputs[0] as HTMLInputElement;
    const nameInput = inputs[1] as HTMLInputElement;
    codeInput.value = 'C002';
    codeInput.dispatchEvent(new Event('input'));
    nameInput.value = '客户 B';
    nameInput.dispatchEvent(new Event('input'));
    await flushPromises();

    const saveButton = [...dialog.querySelectorAll('button')].find(
      (button) => button.textContent?.trim() === '创建并同步凭证',
    ) as HTMLButtonElement;
    saveButton.click();
    await flushPromises();

    expect(createApiKey).toHaveBeenCalledWith(
      expect.objectContaining({ customerCode: 'C002', customerName: '客户 B' }),
    );
    expect(document.body.textContent).toContain('ak_new_key');
    expect(document.body.textContent).toContain(sampleApiKey);
    wrapper.unmount();
  });

  it('switches to API routes and requires ACL confirmation before sync', async () => {
    const wrapper = mount(ApiKeyView, {
      attachTo: document.body,
      global: { plugins: await setupPlugins(), directives: { perm: vPerm } },
    });
    await flushPromises();

    const routeTab = wrapper.findAll('.ak-tab').find((tab) => tab.text().includes('API 路由'));
    await routeTab?.trigger('click');
    await flushPromises();

    expect(getOpenApiRoutePage).toHaveBeenCalled();
    expect(wrapper.text()).toContain('user_page');

    const syncButton = wrapper
      .findAll('button')
      .find((button) => button.text() === '同步 API 路由');
    await syncButton?.trigger('click');
    await flushPromises();

    const dialog = document.body.querySelector('.lx-dialog') as HTMLElement;
    const confirmCheckbox = dialog.querySelector('.ak-check--required input') as HTMLInputElement;
    confirmCheckbox.checked = true;
    confirmCheckbox.dispatchEvent(new Event('change'));
    await flushPromises();

    const startButton = [...dialog.querySelectorAll('button')].find(
      (button) => button.textContent?.trim() === '开始同步',
    ) as HTMLButtonElement;
    startButton.click();
    await flushPromises();

    expect(syncOpenApiRoutes).toHaveBeenCalledWith(true, false);
    expect(document.body.textContent).toContain('全部路由同步成功');
    wrapper.unmount();
  });

  it('请求失败时隐藏旧的密钥行，重试继续使用已提交的筛选', async () => {
    const wrapper = mount(ApiKeyView, {
      attachTo: document.body,
      global: { plugins: await setupPlugins(), directives: { perm: vPerm } },
    });
    await flushPromises();
    expect(wrapper.text()).toContain('客户 A');
    vi.mocked(getApiKeyPage).mockRejectedValueOnce(new Error('network'));
    await wrapper.get('[aria-label="搜索 API Key"]').setValue('expired');
    await wrapper
      .findAll('button')
      .find((node) => node.text() === '查询')
      ?.trigger('click');
    await flushPromises();
    expect(wrapper.text()).toContain('API-Key 列表加载失败');
    expect(wrapper.find('tbody [data-column="customer"]').exists()).toBe(false);
    vi.mocked(getApiKeyPage).mockResolvedValueOnce({
      records: [],
      total: '0',
      pageNum: 1,
      pageSize: 10,
    });
    await wrapper
      .findAll('button')
      .find((node) => node.text() === '重新加载')
      ?.trigger('click');
    await flushPromises();
    expect(vi.mocked(getApiKeyPage).mock.calls.at(-1)?.[0].filters).toMatchObject({
      keyword: 'expired',
    });
  });

  it('路由加载失败时清空旧路由，页面显示明确的重试入口', async () => {
    const wrapper = mount(ApiKeyView, {
      attachTo: document.body,
      global: { plugins: await setupPlugins(), directives: { perm: vPerm } },
    });
    await flushPromises();
    vi.mocked(getOpenApiRoutePage).mockRejectedValueOnce(new Error('network'));
    await wrapper.findAll('.ak-tab')[1]?.trigger('click');
    await flushPromises();
    expect(wrapper.text()).toContain('API 路由加载失败');
    expect(wrapper.text()).not.toContain('user_page');
  });

  it('更多菜单脱离表格裁剪层并在视口内定位', async () => {
    const wrapper = mount(ApiKeyView, {
      attachTo: document.body,
      global: { plugins: await setupPlugins(), directives: { perm: vPerm } },
    });
    await flushPromises();

    const moreButton = wrapper
      .findAll('.ak-actions button')
      .find((button) => button.text().includes('更多'));
    await moreButton?.trigger('click');
    await flushPromises();

    const menu = document.body.querySelector('.ak-menu') as HTMLElement;
    expect(menu).not.toBeNull();
    expect(menu.style.top).toMatch(/px$/);
    expect(menu.style.right).toMatch(/px$/);

    wrapper.unmount();
  });
});

describe('API Key 页签 URL', () => {
  beforeEach(() => {
    document.body.innerHTML = '';
    vi.clearAllMocks();
    vi.mocked(getApiKeyPage).mockResolvedValue({ records: [], total: '0' });
    vi.mocked(getOpenApiRoutePage).mockResolvedValue({ records: [], total: '0' });
  });

  async function render(path = '/system/apikey') {
    const router = createRouter({
      history: createMemoryHistory(),
      routes: [
        { path: '/system/apikey', name: 'system:apikey', component: { template: '<div />' } },
      ],
    });
    await router.push(path);
    await router.isReady();
    const wrapper = mount(ApiKeyView, {
      attachTo: document.body,
      global: { plugins: [setupPinia(), router], directives: { perm: vPerm } },
    });
    await flushPromises();
    return { wrapper, router };
  }

  it('restores the active tab from the URL and loads that table', async () => {
    const { wrapper } = await render('/system/apikey?tab=routes');

    expect(wrapper.get('[role="tab"][aria-selected="true"]').text()).toContain('API 路由');
    expect(getOpenApiRoutePage).toHaveBeenCalled();
    expect(wrapper.find('[aria-label="API 路由筛选"]').exists()).toBe(true);
  });

  it('persists tab changes and follows browser navigation', async () => {
    const { wrapper, router } = await render('/system/apikey?tab=routes');
    const keysTab = wrapper.findAll('[role="tab"]').find((tab) => tab.text().includes('密钥列表'))!;

    await keysTab.trigger('click');
    await flushPromises();
    expect(router.currentRoute.value.query.tab).toBe('keys');
    expect(keysTab.attributes('aria-selected')).toBe('true');

    await router.push('/system/apikey?tab=routes');
    await flushPromises();
    expect(wrapper.get('[role="tab"][aria-selected="true"]').text()).toContain('API 路由');
  });
});
