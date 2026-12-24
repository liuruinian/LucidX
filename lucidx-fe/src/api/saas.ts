import type {
  InboxSummary,
  ImportReport,
  InboxMessage,
  NotificationPreference,
  ProvisionedTenant,
  ProvisionTenantInput,
  SheetFormat,
  StoredFile,
} from '@/types/saas';
import type { LxTablePage, LxTableQuery } from '@/types/table';
import { attachment, requireId, spreadsheetMime, transferTimeout } from './attachment';
import { http } from './http';

export interface UploadFileOptions {
  signal?: AbortSignal;
  onProgress?: (percent: number) => void;
}

function formData(file: File) {
  if (!file.size || file.size > 4 * 1024 * 1024) {
    throw new Error('请选择非空且不超过 4 MiB 的文件');
  }

  const body = new FormData();
  body.append('file', file);
  return body;
}

export function provisionTenant(command: ProvisionTenantInput, key: string) {
  return http.post<unknown, ProvisionedTenant>('/system/tenant/provision', command, {
    headers: { 'Idempotency-Key': key },
    timeout: transferTimeout,
  });
}

export function getFiles(query: LxTableQuery) {
  const keyword = filterText(query.filters.keyword);
  const mediaType = filterText(query.filters.mediaType);
  return http.get<unknown, LxTablePage<StoredFile>>('/system/file/page', {
    params: {
      pageNum: query.pageNum,
      pageSize: query.pageSize,
      orderBy: query.orderBy,
      orderDirection: query.orderDirection,
      ...(keyword ? { keyword } : {}),
      ...(mediaType ? { mediaType } : {}),
    },
  });
}

export function getFile(id: string) {
  return http.get<unknown, StoredFile>(`/system/file/${requireId(id)}`);
}

export function previewFile(id: string) {
  return http.get<unknown, Blob>(`/system/file/${requireId(id)}/preview`, {
    responseType: 'blob',
  });
}

export async function uploadFile(file: File, options: UploadFileOptions = {}) {
  return http.post<unknown, StoredFile>('/system/file', formData(file), {
    timeout: transferTimeout,
    signal: options.signal,
    onUploadProgress: (event) => {
      if (event.total) {
        options.onProgress?.(Math.round((event.loaded * 100) / event.total));
      }
    },
  });
}

export async function downloadFile(id: string) {
  return attachment(`/system/file/${requireId(id)}/download`, 'application/octet-stream');
}

export async function deleteFile(id: string) {
  return http.delete<unknown, void>(`/system/file/${requireId(id)}`);
}

export function getMessages(query: LxTableQuery) {
  const keyword = filterText(query.filters.keyword);
  const notificationType = filterText(query.filters.notificationType);
  const readStatus = filterText(query.filters.readStatus);
  return http.get<unknown, LxTablePage<InboxMessage>>('/system/notification/page', {
    params: {
      pageNum: query.pageNum,
      pageSize: query.pageSize,
      orderBy: query.orderBy,
      orderDirection: query.orderDirection,
      ...(keyword ? { keyword } : {}),
      ...(notificationType ? { notificationType } : {}),
      ...(readStatus ? { readStatus } : {}),
    },
  });
}

export function getInboxSummary() {
  return http.get<unknown, InboxSummary>('/system/notification/summary');
}

export async function markMessageRead(id: string) {
  return http.put<unknown, void>(`/system/notification/${requireId(id)}/read`);
}

export async function markAllMessagesRead() {
  return http.put<unknown, number>('/system/notification/read-all');
}

export function getNotificationPreferences() {
  return http.get<unknown, NotificationPreference[]>('/system/notification/preferences');
}

export async function saveNotificationPreferences(preferences: NotificationPreference[]) {
  return http.put<unknown, void>('/system/notification/preferences', preferences);
}

export async function importAssets(file: File) {
  const extension = file.name.split('.').at(-1)?.toUpperCase();
  if (extension !== 'CSV' && extension !== 'XLSX') {
    throw new Error('仅支持 CSV 或 XLSX 文件');
  }
  return http.post<unknown, ImportReport>('/system/asset/import', formData(file), {
    params: { format: extension },
    timeout: transferTimeout,
  });
}

export function exportAssets(format: SheetFormat) {
  return attachment('/system/asset/export', format === 'CSV' ? 'text/csv' : spreadsheetMime, {
    format,
  });
}

function filterText(value: unknown) {
  return typeof value === 'string' ? value.trim() : '';
}
