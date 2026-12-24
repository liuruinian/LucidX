import { createPinia } from 'pinia';
import { enableAutoUnmount, flushPromises, mount } from '@vue/test-utils';
import { afterEach, beforeAll, beforeEach, describe, expect, it, vi } from 'vitest';
import { createMemoryHistory, createRouter } from 'vue-router';
import * as assetApi from '@/api/asset';
import * as saasApi from '@/api/saas';
import { vPerm } from '@/directives/permission';
import { useAuthStore } from '@/stores/auth';
import AssetView from './asset/index.vue';
import FileView from './file/index.vue';
import NotificationView from './notification/index.vue';

vi.mock('@/api/asset');
vi.mock('@/api/saas');
enableAutoUnmount(afterEach);

beforeAll(() => {
  vi.stubGlobal(
    'ResizeObserver',
    vi.fn(() => ({ observe: vi.fn(), unobserve: vi.fn(), disconnect: vi.fn() })),
  );
  Element.prototype.scrollIntoView = vi.fn();
});

beforeEach(() => {
  vi.resetAllMocks();
  vi.mocked(assetApi.getAssetPage).mockResolvedValue({ records: [], total: '0' });
  vi.mocked(saasApi.getFiles).mockResolvedValue({ records: [], total: '0' });
  vi.mocked(saasApi.getMessages).mockResolvedValue({ records: [], total: '0' });
  vi.mocked(saasApi.getInboxSummary).mockResolvedValue({
    unreadCount: 0,
    availableTypes: [],
    channelStatuses: [],
  });
});

async function render(
  view: typeof AssetView | typeof FileView | typeof NotificationView,
  path: string,
) {
  const pinia = createPinia();
  useAuthStore(pinia).profile = {
    userId: '1',
    username: 'admin',
    tenantId: '1',
    tenantCode: 'test',
    isolation: 'ROW',
    roles: [],
    permissions: ['*'],
    sessionVersion: 0,
  };
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [{ path: path.split('?')[0], name: 'list', component: { template: '<div />' } }],
  });
  await router.push(path);
  await router.isReady();
  const wrapper = mount(view, {
    attachTo: document.body,
    global: { plugins: [pinia, router], directives: { perm: vPerm } },
  });
  await flushPromises();
  return { wrapper, router };
}

describe('列表历史导航错误', () => {
  it('shows file load failures triggered by browser navigation', async () => {
    vi.mocked(saasApi.getFiles)
      .mockResolvedValueOnce({ records: [], total: '0' })
      .mockRejectedValueOnce(new Error('文件读取失败'));
    const { wrapper, router } = await render(FileView, '/system/file?file_page=1');

    await router.push('/system/file?file_page=2');
    await flushPromises();

    expect(wrapper.get('[role="alert"]').text()).toContain('文件读取失败');
  });

  it('shows asset load failures triggered by browser navigation', async () => {
    vi.mocked(assetApi.getAssetPage)
      .mockResolvedValueOnce({ records: [], total: '0' })
      .mockRejectedValueOnce(new Error('资产读取失败'));
    const { wrapper, router } = await render(AssetView, '/system/asset?asset_page=1');

    await router.push('/system/asset?asset_page=2');
    await flushPromises();

    expect(wrapper.get('[role="alert"]').text()).toContain('资产读取失败');
  });

  it('shows notification load failures triggered by browser navigation', async () => {
    vi.mocked(saasApi.getMessages)
      .mockResolvedValueOnce({ records: [], total: '0' })
      .mockRejectedValueOnce(new Error('消息读取失败'));
    const { wrapper, router } = await render(
      NotificationView,
      '/system/notification?notification_page=1',
    );

    await router.push('/system/notification?notification_page=2');
    await flushPromises();

    expect(wrapper.get('[role="alert"]').text()).toContain('消息读取失败');
  });
});
