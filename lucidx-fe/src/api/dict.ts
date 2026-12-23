import type {
  DictItem,
  DictItemCreateInput,
  DictItemUpdateInput,
  DictImportResult,
  DictPageQuery,
  DictSelection,
  DictType,
  DictTypeCreateInput,
  DictTypeUpdateInput,
} from '@/types/system';
import type { LxTablePage } from '@/types/table';
import { pageParams } from './system';
import { http } from './http';

export async function getDictTypeTree(keyword = '', status = '') {
  const response = await http.get<DictType[]>('/system/dict/type/tree', {
    params: { keyword, status },
  });
  return response as unknown as DictType[];
}

export function createDictType(input: DictTypeCreateInput) {
  return http.post<string, string>('/system/dict/type', input);
}

export function updateDictType(input: DictTypeUpdateInput) {
  return http.put<void>('/system/dict/type', input);
}

export function deleteDictType(id: string, expectedRevision?: string) {
  return http.delete<void>(`/system/dict/type/${id}`, { params: { expectedRevision } });
}

export async function getDictPage(query: DictPageQuery) {
  const typeCode = String(query.filters.typeCode ?? query.typeCode ?? '').trim();
  const keyword = String(query.filters.keyword ?? query.keyword ?? '').trim();
  const status = String(query.filters.status ?? query.status ?? '');
  if (!typeCode) throw new Error('请先选择字典类型。');
  const page = await http.get<LxTablePage<DictItem>, LxTablePage<DictItem>>('/system/dict/page', {
    params: {
      ...pageParams(query),
      typeCode,
      keyword: keyword || undefined,
      status: status || undefined,
      orderBy: query.orderBy === 'sortNo' ? 'sort_no' : query.orderBy,
    },
  });
  if (
    !Array.isArray(page?.records) ||
    page.records.some(
      (row) =>
        row.typeCode !== typeCode || typeof row.id !== 'string' || !/^[1-9]\d*$/.test(row.id),
    ) ||
    new Set(page.records.map((row) => row.id)).size !== page.records.length
  )
    throw new Error('字典项与当前类型不一致，请重新加载。');
  return page;
}

export async function getDictItems(typeCode: string) {
  const response = await http.get<DictItem[]>(`/system/dict/${encodeURIComponent(typeCode)}/items`);
  return response as unknown as DictItem[];
}

export function createDictItem(input: DictItemCreateInput) {
  return http.post<string, string>('/system/dict', input);
}

export function updateDictItem(input: DictItemUpdateInput) {
  return http.put<void>('/system/dict', input);
}

export function deleteDictItem(id: string, expectedRevision?: string) {
  return http.delete<void>(`/system/dict/${id}`, { params: { expectedRevision } });
}

export function changeDictItemStatus(
  ids: string[],
  status: DictItem['status'],
  selection?: DictSelection,
) {
  return http.put<void>('/system/dict/batch/status', { ids, status, ...selection });
}

export function batchDeleteDictItems(ids: string[], selection?: DictSelection) {
  return http.post<void>('/system/dict/batch/delete', { ids, ...selection });
}

export async function importDictCsv(file: File, upsert: boolean, typeCode?: string) {
  const formData = new FormData();
  formData.append('file', file);
  const response = await http.post<DictImportResult>('/system/dict/import', formData, {
    params: { upsert, typeCode },
    headers: { 'Content-Type': 'multipart/form-data' },
  });
  return response as unknown as DictImportResult;
}

export async function exportDictCsv(params: {
  typeCode: string;
  keyword?: string;
  status?: string;
  ids?: string[];
  orderBy?: string;
  orderDirection?: string;
}) {
  const { ids, typeCode } = params;
  if (!typeCode || (ids && (!ids.length || ids.some((id) => !/^[1-9]\d*$/.test(id))))) {
    throw new Error('请先核对要导出的字典项。');
  }
  const response = await http.get<Blob, Blob>('/system/dict/export', {
    params: {
      ...params,
      ids: ids?.join(','),
      orderBy: params.orderBy === 'sortNo' ? 'sort_no' : params.orderBy,
    },
    responseType: 'blob',
  });
  if (!(response instanceof Blob) || !response.size || !/^text\/csv(?:;|$)/i.test(response.type)) {
    throw new Error('未收到有效的 CSV 文件，请重新导出。');
  }
  return response;
}
