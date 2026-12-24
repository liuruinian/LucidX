import { beforeEach, describe, expect, it, vi } from 'vitest';
import type { InboxMessage, NotificationPreference } from '@/types/saas';
import {
  getFile,
  getInboxSummary,
  getFiles,
  getMessages,
  getNotificationPreferences,
  markAllMessagesRead,
  previewFile,
  saveNotificationPreferences,
  uploadFile,
} from './saas';
import { http } from './http';

vi.mock('./http', () => ({
  http: {
    get: vi.fn(),
    post: vi.fn(),
    put: vi.fn(),
  },
}));

const message: InboxMessage = {
  id: '1',
  subject: '安全提醒',
  body: '请检查登录设备',
  notificationType: 'SECURITY',
  createdAt: '2026-12-24T10:00:00Z',
  readAt: null,
};

const storedFile = {
  id: '42',
  fileName: 'sample.txt',
  mediaType: 'text/plain',
  byteSize: '4',
  sha256: 'a'.repeat(64),
};

describe('文件管理接口', () => {
  beforeEach(() => vi.resetAllMocks());

  it('发送文件分页、排序和已提交的筛选条件', async () => {
    vi.mocked(http.get).mockResolvedValue({ records: [storedFile], total: '1' });

    await getFiles({
      pageNum: 2,
      pageSize: 20,
      orderBy: 'file_name',
      orderDirection: 'ASC',
      filters: { keyword: ' sample ', mediaType: 'text/plain' },
    });

    expect(http.get).toHaveBeenCalledWith('/system/file/page', {
      params: {
        pageNum: 2,
        pageSize: 20,
        orderBy: 'file_name',
        orderDirection: 'ASC',
        keyword: 'sample',
        mediaType: 'text/plain',
      },
    });
  });

  it('读取详情并请求 Blob 预览', async () => {
    const blob = new Blob(['safe'], { type: 'text/plain' });
    vi.mocked(http.get).mockResolvedValueOnce(storedFile).mockResolvedValueOnce(blob);

    await expect(getFile('42')).resolves.toEqual(storedFile);
    await expect(previewFile('42')).resolves.toBe(blob);

    expect(http.get).toHaveBeenNthCalledWith(1, '/system/file/42');
    expect(http.get).toHaveBeenNthCalledWith(2, '/system/file/42/preview', {
      responseType: 'blob',
    });
  });

  it('上传时转发取消信号并计算百分比', async () => {
    const file = new File(['safe'], 'sample.txt', { type: 'text/plain' });
    const controller = new AbortController();
    const progress = vi.fn();
    vi.mocked(http.post).mockImplementation((_url, _body, config) => {
      config?.onUploadProgress?.({ loaded: 45, total: 100 } as never);
      return Promise.resolve(storedFile);
    });

    await expect(
      uploadFile(file, { signal: controller.signal, onProgress: progress }),
    ).resolves.toEqual(storedFile);

    expect(progress).toHaveBeenCalledWith(45);
    expect(http.post).toHaveBeenCalledWith(
      '/system/file',
      expect.any(FormData),
      expect.objectContaining({ signal: controller.signal, timeout: expect.any(Number) }),
    );
  });
});

describe('通知中心接口', () => {
  beforeEach(() => vi.resetAllMocks());

  it('发送分页、排序和已提交的通知筛选条件', async () => {
    vi.mocked(http.get).mockResolvedValue({ records: [message], total: '1' });

    await getMessages({
      pageNum: 2,
      pageSize: 20,
      orderBy: 'created_at',
      orderDirection: 'DESC',
      filters: { keyword: ' 安全 ', notificationType: 'SECURITY', readStatus: 'UNREAD' },
    });

    expect(http.get).toHaveBeenCalledWith('/system/notification/page', {
      params: {
        pageNum: 2,
        pageSize: 20,
        orderBy: 'created_at',
        orderDirection: 'DESC',
        keyword: '安全',
        notificationType: 'SECURITY',
        readStatus: 'UNREAD',
      },
    });
  });

  it('读取未读与渠道状态摘要', async () => {
    vi.mocked(http.get).mockResolvedValue({
      unreadCount: 2,
      availableTypes: [],
      channelStatuses: [],
    });

    await getInboxSummary();

    expect(http.get).toHaveBeenCalledWith('/system/notification/summary');
  });

  it('批量标记已读', async () => {
    vi.mocked(http.put).mockResolvedValue(2);

    await expect(markAllMessagesRead()).resolves.toBe(2);

    expect(http.put).toHaveBeenCalledWith('/system/notification/read-all');
  });

  it('读取并保存当前用户的通知偏好', async () => {
    const preferences: NotificationPreference[] = [
      { channel: 'IN_APP', notificationType: 'SECURITY', enabled: false },
    ];
    vi.mocked(http.get).mockResolvedValue(preferences);
    vi.mocked(http.put).mockResolvedValue(undefined);

    await expect(getNotificationPreferences()).resolves.toEqual(preferences);
    await saveNotificationPreferences(preferences);

    expect(http.get).toHaveBeenCalledWith('/system/notification/preferences');
    expect(http.put).toHaveBeenCalledWith('/system/notification/preferences', preferences);
  });
});
