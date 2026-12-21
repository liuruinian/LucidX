import type {
  DictItem,
  DictItemCreateInput,
  DictItemUpdateInput,
  DictImportResult,
  DictPageQuery,
  DictType,
  DictTypeCreateInput,
  DictTypeUpdateInput,
} from '@/types/system';
import { getPage } from './system';
import { http } from './http';

export async function getDictTypeTree(keyword = '', status = '') {
  const response = await http.get<DictType[]>('/system/dict/type/tree', {
    params: { keyword, status },
  });
  return response as unknown as DictType[];
}

export function createDictType(input: DictTypeCreateInput) {
  return http.post<string>('/system/dict/type', input);
}

export function updateDictType(input: DictTypeUpdateInput) {
  return http.put<void>('/system/dict/type', input);
}

export function deleteDictType(id: string) {
  return http.delete<void>(`/system/dict/type/${id}`);
}

export function getDictPage(query: DictPageQuery) {
  return getPage<DictItem>('/system/dict/page', query);
}

export async function getDictItems(typeCode: string) {
  const response = await http.get<DictItem[]>(`/system/dict/${encodeURIComponent(typeCode)}/items`);
  return response as unknown as DictItem[];
}

export function createDictItem(input: DictItemCreateInput) {
  return http.post<string>('/system/dict', input);
}

export function updateDictItem(input: DictItemUpdateInput) {
  return http.put<void>('/system/dict', input);
}

export function deleteDictItem(id: string) {
  return http.delete<void>(`/system/dict/${id}`);
}

export function changeDictItemStatus(ids: string[], status: DictItem['status']) {
  return http.put<void>('/system/dict/batch/status', { ids, status });
}

export function batchDeleteDictItems(ids: string[]) {
  return http.post<void>('/system/dict/batch/delete', { ids });
}

export async function importDictCsv(file: File, upsert: boolean) {
  const formData = new FormData();
  formData.append('file', file);
  const response = await http.post<DictImportResult>('/system/dict/import', formData, {
    params: { upsert },
    headers: { 'Content-Type': 'multipart/form-data' },
  });
  return response as unknown as DictImportResult;
}

export async function exportDictCsv(params: {
  typeCode?: string;
  keyword?: string;
  status?: string;
}) {
  const response = await http.get<Blob>('/system/dict/export', {
    params,
    responseType: 'blob',
  });
  return response as unknown as Blob;
}
