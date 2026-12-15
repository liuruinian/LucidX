import type { LxTablePage } from '@/types/table';
import type { SystemPageQuery } from '@/types/system';
import { http } from './http';

export function pageParams(query: SystemPageQuery) {
  return {
    pageNum: query.pageNum,
    pageSize: query.pageSize,
    orderBy: query.orderBy,
    orderDirection: query.orderDirection,
    keyword: query.keyword,
    status: query.status,
  };
}

export async function getPage<T>(url: string, query: SystemPageQuery): Promise<LxTablePage<T>> {
  const response = await http.get<LxTablePage<T>>(url, { params: pageParams(query) });
  return response as unknown as LxTablePage<T>;
}
