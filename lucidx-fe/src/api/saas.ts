import type {
  ImportReport,
  InboxMessage,
  ProvisionedTenant,
  ProvisionTenantInput,
  SheetFormat,
  StoredFile,
} from '@/types/saas';
import type { LxTableQuery } from '@/types/table';
import { http } from './http';
import { getPage } from './system';

const transferTimeout = 90_000;
const spreadsheetMime = 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet';

function requireId(id: string) {
  if (!/^[1-9]\d{0,18}$/.test(id)) {
    throw new Error('主键无效');
  }
  return id;
}

function formData(file: File) {
  if (!file.size || file.size > 4 * 1024 * 1024) {
    throw new Error('请选择非空且不超过 4 MiB 的文件');
  }

  const body = new FormData();
  body.append('file', file);
  return body;
}

async function attachment(url: string, mime: string, params?: { format: SheetFormat }) {
  const blob = await http.get<unknown, Blob>(url, {
    params,
    responseType: 'blob',
    timeout: transferTimeout,
  });
  if (!(blob instanceof Blob) || !blob.size || blob.type.split(';')[0] !== mime) {
    throw new Error('下载响应无效');
  }
  return blob;
}

export function provisionTenant(command: ProvisionTenantInput, key: string) {
  return http.post<unknown, ProvisionedTenant>('/system/tenant/provision', command, {
    headers: { 'Idempotency-Key': key },
    timeout: transferTimeout,
  });
}

export function getFiles(query: LxTableQuery) {
  return getPage<StoredFile>('/system/file/page', query);
}

export async function uploadFile(file: File) {
  return http.post<unknown, StoredFile>('/system/file', formData(file), {
    timeout: transferTimeout,
  });
}

export async function downloadFile(id: string) {
  return attachment(`/system/file/${requireId(id)}/download`, 'application/octet-stream');
}

export async function deleteFile(id: string) {
  return http.delete<unknown, void>(`/system/file/${requireId(id)}`);
}

export function getMessages(query: LxTableQuery) {
  return getPage<InboxMessage>('/system/notification/page', query);
}

export async function markMessageRead(id: string) {
  return http.put<unknown, void>(`/system/notification/${requireId(id)}/read`);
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
