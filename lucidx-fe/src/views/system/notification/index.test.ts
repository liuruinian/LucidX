import { createPinia } from 'pinia';
import { enableAutoUnmount, flushPromises, mount } from '@vue/test-utils';
import { afterEach, beforeAll, beforeEach, describe, expect, it, vi } from 'vitest';
import { createMemoryHistory, createRouter } from 'vue-router';
import {
  getInboxSummary,
  getMessages,
  getNotificationPreferences,
  markAllMessagesRead,
  markMessageRead,
  saveNotificationPreferences,
} from '@/api/saas';
import LxSelect from '@/components/ui/LxSelect.vue';
import { vPerm } from '@/directives/permission';
import { useAuthStore } from '@/stores/auth';
import type { InboxMessage, InboxSummary, NotificationPreference } from '@/types/saas';
import NotificationView from './index.vue';

vi.mock('@/api/saas', () => ({
  getInboxSummary: vi.fn(),
  getMessages: vi.fn(),
  getNotificationPreferences: vi.fn(),
  markAllMessagesRead: vi.fn(),
  markMessageRead: vi.fn(),
  saveNotificationPreferences: vi.fn(),
}));

enableAutoUnmount(afterEach);

const message: InboxMessage = {
  id: '1',
  subject: '安全提醒',
  body: '请检查登录设备',
  notificationType: 'SECURITY',
  createdAt: '2026-12-24T10:00:00Z',
  readAt: null,
};

const summary: InboxSummary = {
  unreadCount: 2,
  availableTypes: ['SECURITY', 'SYSTEM'],
  channelStatuses: [
    { channel: 'IN_APP', ready: 1, sending: 0, delivered: 4, dead: 0, lastDeliveredAt: null },
    { channel: 'SMTP', ready: 0, sending: 1, delivered: 2, dead: 1, lastDeliveredAt: null },
    { channel: 'WEBHOOK', ready: 0, sending: 0, delivered: 0, dead: 0, lastDeliveredAt: null },
  ],
};

const preferences: NotificationPreference[] = [
  { channel: 'IN_APP', notificationType: 'SECURITY', enabled: true },
  { channel: 'SMTP', notificationType: 'SECURITY', enabled: false },
];

beforeAll(() => {
  vi.stubGlobal(
    'ResizeObserver',
    vi.fn(() => ({ observe: vi.fn(), unobserve: vi.fn(), disconnect: vi.fn() })),
  );
  Element.prototype.scrollIntoView = vi.fn();
});

function button(label: string, root: ParentNode = document.body) {
  return [...root.querySelectorAll<HTMLButtonElement>('button')].find(
    (item) => item.textContent?.trim() === label,
  );
}

function select(wrapper: Awaited<ReturnType<typeof mountView>>, label: string) {
  return wrapper
    .findAllComponents(LxSelect)
    .find((component) => component.props('label') === label);
}

async function mountView(query = '') {
  const pinia = createPinia();
  useAuthStore(pinia).profile = {
    userId: '1',
    username: 'admin',
    tenantId: '1',
    tenantCode: 'platform',
    isolation: 'ROW',
    permissions: ['*'],
    roles: ['ROLE_ADMIN'],
    sessionVersion: '0',
  };
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [{ path: '/system/notification', component: NotificationView }],
  });
  await router.push(`/system/notification${query}`);
  await router.isReady();
  const wrapper = mount(NotificationView, {
    attachTo: document.body,
    global: { plugins: [pinia, router], directives: { perm: vPerm } },
  });
  await flushPromises();
  return wrapper;
}

beforeEach(() => {
  document.body.innerHTML = '';
  vi.resetAllMocks();
  vi.mocked(getMessages).mockResolvedValue({ records: [message], total: '1' });
  vi.mocked(getInboxSummary).mockResolvedValue(summary);
  vi.mocked(getNotificationPreferences).mockResolvedValue(preferences);
  vi.mocked(markMessageRead).mockResolvedValue(undefined);
  vi.mocked(markAllMessagesRead).mockResolvedValue(0);
  vi.mocked(saveNotificationPreferences).mockResolvedValue(undefined);
});

describe('消息中心', () => {
  it('显示未读徽标、通知类型和当前用户渠道状态', async () => {
    const wrapper = await mountView();

    expect(getMessages).toHaveBeenCalled();
    expect(getInboxSummary).toHaveBeenCalled();
    expect(wrapper.get('[aria-label="未读消息数"]').text()).toContain('2');
    expect(wrapper.text()).toContain('安全提醒');
    expect(wrapper.get('[aria-label="通知渠道状态"]').text()).toContain('站内信');
    expect(wrapper.get('[aria-label="通知渠道状态"]').text()).toContain('待发送 1');
    expect(wrapper.get('[aria-label="通知渠道状态"]').text()).toContain('死信 1');
  });

  it('从 URL 恢复筛选并提交关键字、类型和阅读状态', async () => {
    const wrapper = await mountView(
      '?notification_keyword=安全&notification_notificationType=SECURITY&notification_readStatus=UNREAD',
    );

    expect(wrapper.get('input[aria-label="消息关键字"]').element).toHaveProperty('value', '安全');
    expect(vi.mocked(getMessages).mock.calls.at(-1)?.[0]).toMatchObject({
      pageNum: 1,
      pageSize: 10,
      filters: { keyword: '安全', notificationType: 'SECURITY', readStatus: 'UNREAD' },
    });

    await wrapper.get('input[aria-label="消息关键字"]').setValue(' 登录 ');
    await select(wrapper, '消息类型')?.vm.$emit('update:modelValue', 'SYSTEM');
    await select(wrapper, '阅读状态')?.vm.$emit('update:modelValue', 'READ');
    button('查询')?.click();
    await flushPromises();

    expect(vi.mocked(getMessages).mock.calls.at(-1)?.[0]).toMatchObject({
      pageNum: 1,
      filters: { keyword: '登录', notificationType: 'SYSTEM', readStatus: 'READ' },
    });
  });

  it('批量已读后刷新列表和未读摘要', async () => {
    const wrapper = await mountView();
    vi.mocked(getInboxSummary).mockResolvedValue({ ...summary, unreadCount: 0 });

    button('全部标为已读')?.click();
    await flushPromises();

    expect(markAllMessagesRead).toHaveBeenCalledOnce();
    expect(getMessages).toHaveBeenCalledTimes(2);
    expect(getInboxSummary).toHaveBeenCalledTimes(2);
    expect(wrapper.get('[aria-label="未读消息数"]').text()).toContain('0');
  });

  it('按有界批次连续标记已读，直到服务端返回不足一批', async () => {
    await mountView();
    vi.mocked(getInboxSummary).mockResolvedValue({ ...summary, unreadCount: 0 });
    vi.mocked(markAllMessagesRead).mockResolvedValueOnce(1000).mockResolvedValueOnce(1);

    button('全部标为已读')?.click();
    await flushPromises();

    expect(markAllMessagesRead).toHaveBeenCalledTimes(2);
    expect(getMessages).toHaveBeenCalledTimes(2);
    expect(getInboxSummary).toHaveBeenCalledTimes(2);
  });

  it('偏好弹窗读取当前设置并保存可访问的渠道开关', async () => {
    await mountView();

    button('通知偏好')?.click();
    await flushPromises();

    const dialog = document.body.querySelector<HTMLElement>('[role="dialog"]');
    expect(dialog).not.toBeNull();
    expect(getNotificationPreferences).toHaveBeenCalledOnce();
    expect(dialog?.textContent).toContain('通知偏好');
    const inboxSwitch = dialog?.querySelector<HTMLButtonElement>(
      '[role="switch"][aria-label="站内信 · SECURITY 通知"]',
    );
    expect(inboxSwitch).toBeDefined();
    inboxSwitch?.click();
    await flushPromises();
    button('保存', dialog!)?.click();
    await flushPromises();

    expect(saveNotificationPreferences).toHaveBeenCalledWith(
      expect.arrayContaining([{ channel: 'IN_APP', notificationType: 'SECURITY', enabled: false }]),
    );
    expect(document.body.querySelector('[role="dialog"]')).toBeNull();
  });

  it('列表失败保留筛选并可重试，筛选无结果时给出明确文案', async () => {
    vi.mocked(getMessages)
      .mockRejectedValueOnce(new Error('消息加载失败'))
      .mockResolvedValueOnce({ records: [], total: '0' });
    const wrapper = await mountView('?notification_keyword=missing');

    expect(wrapper.get('[role="alert"]').text()).toContain('消息加载失败');
    button('重新加载')?.click();
    await flushPromises();

    expect(getMessages).toHaveBeenCalledTimes(2);
    expect(wrapper.text()).toContain('没有匹配的站内消息');
    expect(wrapper.find('nav[aria-label="分页"]').exists()).toBe(false);
  });
});
