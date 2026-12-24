// lucidx-codegen:v1 system:asset
import { http } from './http';
import type { Asset, AssetInput } from '@/types/asset';
import type { LxTablePage, LxTableQuery } from '@/types/table';

const endpoint = '/system/asset';

function resource(id: string): string {
  if (!/^[1-9]\d{0,18}$/.test(id)) {
    throw new Error('资产主键无效');
  }
  return `${endpoint}/${id}`;
}

export function getAssetPage(query: LxTableQuery): Promise<LxTablePage<Asset>> {
  const params = {
    pageNum: query.pageNum,
    pageSize: query.pageSize,
    orderBy: query.orderBy,
    orderDirection: query.orderDirection,
    code: query.filters.code || undefined,
  };
  return http.get<unknown, LxTablePage<Asset>>(`${endpoint}/page`, { params });
}

export function getAsset(id: string): Promise<Asset> {
  return http.get<unknown, Asset>(resource(id));
}

export function createAsset(input: AssetInput): Promise<string> {
  return http.post<unknown, string>(endpoint, input);
}

export function updateAsset(id: string, input: AssetInput): Promise<void> {
  return http.put<unknown, void>(resource(id), input);
}

export function deleteAsset(id: string): Promise<void> {
  return http.delete<unknown, void>(resource(id));
}
