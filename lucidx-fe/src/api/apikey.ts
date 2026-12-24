import type { LxTablePage } from '@/types/table';
import type {
  ApiKeyAuthorization,
  ApiKeyCreateInput,
  ApiKeyCredential,
  ApiKeyDebugInput,
  ApiKeyDebugResult,
  ApiKeyItem,
  ApiKeyPageQuery,
  ApiKeySecretResult,
  ApiKeySyncResult,
  ApiKeyUpdateInput,
  BindUserOption,
  OpenApiRoute,
  OpenApiRouteCreateInput,
  OpenApiRouteSyncResult,
  OpenApiRouteUpdateInput,
} from '@/types/apikey';
import { http } from './http';

export async function getApiKeyPage(query: ApiKeyPageQuery): Promise<LxTablePage<ApiKeyItem>> {
  const response = await http.get<LxTablePage<ApiKeyItem>>('/system/apikey/page', {
    params: {
      pageNum: query.pageNum,
      pageSize: query.pageSize,
      orderBy: query.orderBy,
      orderDirection: query.orderDirection,
      keyword: query.keyword || undefined,
      status: query.status === '' ? undefined : query.status,
      bindStatus: query.bindStatus === '' ? undefined : query.bindStatus,
    },
  });
  return response as unknown as LxTablePage<ApiKeyItem>;
}

export async function getApiKey(id: string): Promise<ApiKeyItem> {
  const response = await http.get<ApiKeyItem>(`/system/apikey/${id}`);
  return response as unknown as ApiKeyItem;
}

export async function createApiKey(input: ApiKeyCreateInput): Promise<ApiKeySecretResult> {
  const response = await http.post<ApiKeySecretResult>('/system/apikey', input);
  return response as unknown as ApiKeySecretResult;
}

export function updateApiKey(input: ApiKeyUpdateInput) {
  return http.put<void>('/system/apikey', input);
}

export function deleteApiKey(id: string, expectedVersion?: string) {
  return http.delete<void>(`/system/apikey/${id}`, { params: { expectedVersion } });
}

export async function getApiKeyCredential(id: string): Promise<ApiKeyCredential> {
  const response = await http.get<ApiKeyCredential>(`/system/apikey/${id}/credential`);
  return response as unknown as ApiKeyCredential;
}

export async function rotateApiKeySecret(
  id: string,
  expectedVersion?: string,
): Promise<ApiKeySecretResult> {
  const response = await http.post<ApiKeySecretResult>(`/system/apikey/${id}/rotate-secret`, null, {
    params: { expectedVersion },
  });
  return response as unknown as ApiKeySecretResult;
}

export function bindApiKey(id: string, userId: string, expectedVersion?: string) {
  return http.put<void>(`/system/apikey/${id}/bind`, { userId, expectedVersion });
}

export function unbindApiKey(id: string, expectedVersion?: string) {
  return http.put<void>(`/system/apikey/${id}/unbind`, { expectedVersion });
}

export function changeApiKeyStatus(id: string, status: number, expectedVersion?: string) {
  return http.put<void>(`/system/apikey/${id}/status`, { status, expectedVersion });
}

export async function getApiKeyAuthorization(id: string): Promise<ApiKeyAuthorization> {
  const response = await http.get<ApiKeyAuthorization>(`/system/apikey/${id}/routes`);
  return response as unknown as ApiKeyAuthorization;
}

export async function saveApiKeyAuthorization(
  id: string,
  routeIds: string[],
  expectedVersion?: string,
): Promise<ApiKeySyncResult> {
  const response = await http.put<ApiKeySyncResult>(`/system/apikey/${id}/routes`, {
    routeIds,
    expectedVersion,
  });
  return response as unknown as ApiKeySyncResult;
}

export async function syncApiKey(id: string): Promise<ApiKeySyncResult> {
  const response = await http.post<ApiKeySyncResult>(`/system/apikey/${id}/sync`);
  return response as unknown as ApiKeySyncResult;
}

export async function getBindableUsers(keyword = '') {
  const response = await http.get<BindUserOption[]>('/system/apikey/users', {
    params: { keyword: keyword || undefined },
  });
  return response as unknown as BindUserOption[];
}

export async function getOpenApiRoutePage(query: {
  pageNum: number;
  pageSize: number;
  orderBy?: string;
  orderDirection?: string;
  keyword?: string;
  status?: string;
}): Promise<LxTablePage<OpenApiRoute>> {
  const response = await http.get<LxTablePage<OpenApiRoute>>('/system/apikey/routes/page', {
    params: {
      pageNum: query.pageNum,
      pageSize: query.pageSize,
      orderBy: query.orderBy,
      orderDirection: query.orderDirection,
      keyword: query.keyword || undefined,
      status: query.status || undefined,
    },
  });
  return response as unknown as LxTablePage<OpenApiRoute>;
}

export async function createOpenApiRoute(input: OpenApiRouteCreateInput): Promise<string> {
  const response = await http.post<string>('/system/apikey/routes', input);
  return response as unknown as string;
}

export function updateOpenApiRoute(input: OpenApiRouteUpdateInput) {
  return http.put<void>('/system/apikey/routes', input);
}

export function deleteOpenApiRoute(id: string, expectedVersion?: string) {
  return http.delete<void>(`/system/apikey/routes/${id}`, { params: { expectedVersion } });
}

export async function syncOpenApiRoutes(
  confirmAcl: boolean,
  cleanup: boolean,
): Promise<OpenApiRouteSyncResult> {
  const response = await http.post<OpenApiRouteSyncResult>('/system/apikey/routes/sync', {
    confirmAcl,
    cleanup,
  });
  return response as unknown as OpenApiRouteSyncResult;
}

export async function debugApiKeyRequest(input: ApiKeyDebugInput): Promise<ApiKeyDebugResult> {
  const response = await http.post<ApiKeyDebugResult>('/system/apikey/debug/request', input);
  return response as unknown as ApiKeyDebugResult;
}
