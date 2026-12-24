import { flushPromises, mount } from '@vue/test-utils';
import { createPinia } from 'pinia';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { getFiles, getInboxSummary, getMessages, markMessageRead } from '@/api/saas';
import { vPerm } from '@/directives/permission';
import { useAuthStore } from '@/stores/auth';
import AssetTools from './asset/AssetTools.vue';
import FileView from './file/index.vue';
import Inbox from './notification/index.vue';

vi.mock('@/api/saas', () => ({
  getFiles: vi.fn(),
  getInboxSummary: vi.fn(),
  getMessages: vi.fn(),
  getNotificationPreferences: vi.fn(),
  markAllMessagesRead: vi.fn(),
  markMessageRead: vi.fn(),
  saveNotificationPreferences: vi.fn(),
  deleteFile: vi.fn(),
  uploadFile: vi.fn(),
  downloadFile: vi.fn(),
  exportAssets: vi.fn(),
  importAssets: vi.fn(),
}));

function account(...permissions: string[]) {
  const pinia = createPinia();
  useAuthStore(pinia).profile = {
    userId: '42',
    username: 'member',
    tenantId: '2',
    tenantCode: 'acme',
    isolation: 'ROW',
    permissions,
    roles: ['MEMBER'],
    sessionVersion: '0',
  };

  return { plugins: [pinia], directives: { perm: vPerm } };
}

describe('SaaS 业务页面', () => {
  beforeEach(() => {
    vi.resetAllMocks();
  });

  it('does not offer bulk actions without both grants', () => {
    const limited = mount(AssetTools, {
      props: { loading: false },
      global: account('system:asset:import', 'system:asset:export'),
    });

    expect(limited.text()).not.toContain('导入资产');
    expect(limited.text()).not.toContain('导出资产');
    limited.unmount();

    const allowed = mount(AssetTools, {
      props: { loading: false },
      global: account('system:asset:*'),
    });

    expect(allowed.text()).toContain('导入资产');
    expect(allowed.text()).toContain('导出资产');
    allowed.unmount();
  });

  it('reports file query failures and supports empty retries without exposing upload', async () => {
    vi.mocked(getFiles)
      .mockRejectedValueOnce(new Error('服务暂不可用'))
      .mockResolvedValueOnce({ records: [], total: '0' });
    const view = mount(FileView, { global: account('system:file:list') });
    await flushPromises();

    expect(view.get('[role="alert"]').text()).toContain('服务暂不可用');
    expect(view.text()).not.toContain('上传文件');
    const retry = view.findAll('button').find((button) => button.text() === '刷新');
    await retry?.trigger('click');
    await flushPromises();

    expect(getFiles).toHaveBeenCalledTimes(2);
    expect(view.text()).toContain('暂无文件');
    view.unmount();
  });

  it('renders untrusted notification text literally and refreshes the read state', async () => {
    const message = {
      id: '9007199254740993',
      subject: '欢迎',
      body: '<img src=x onerror="fail()">',
      notificationType: 'SYSTEM',
      createdAt: '2026-01-01T12:00:00Z',
      readAt: null,
    };
    vi.mocked(getInboxSummary).mockResolvedValue({
      unreadCount: 1,
      availableTypes: ['SYSTEM'],
      channelStatuses: [],
    });
    vi.mocked(getMessages)
      .mockResolvedValueOnce({ records: [message], total: '1' })
      .mockResolvedValueOnce({
        records: [{ ...message, readAt: message.createdAt }],
        total: '1',
      });
    const view = mount(Inbox, { global: account('system:notification:*') });
    await flushPromises();

    expect(view.text()).toContain(message.body);
    expect(view.find('img').exists()).toBe(false);
    const read = view.findAll('button').find((button) => button.text() === '标为已读');
    await read?.trigger('click');
    await flushPromises();

    expect(markMessageRead).toHaveBeenCalledWith(message.id);
    expect(view.find('tbody').text()).not.toContain('标为已读');
    expect(view.text()).toContain('已读');
    view.unmount();
  });
});
