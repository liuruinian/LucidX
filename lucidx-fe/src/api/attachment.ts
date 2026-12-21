import { http } from './http';

export const transferTimeout = 90_000;
export const spreadsheetMime = 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet';

export function requireId(id: string) {
  if (!/^[1-9]\d{0,18}$/.test(id)) {
    throw new Error('主键无效');
  }
  return id;
}

export async function attachment(
  url: string,
  mime: string,
  params?: { format: string; from?: string; to?: string },
) {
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
