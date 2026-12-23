import type {
  Tenant,
  TenantCreateInput,
  TenantDeletion,
  TenantPackageConfig,
  TenantPackagePreview,
  TenantUpdateInput,
  SystemPageQuery,
} from '@/types/system';
import type { LxTablePage } from '@/types/table';
import { pageParams } from './system';
import { http } from './http';

type TenantPage = LxTablePage<Tenant> & { provisioningEnabled?: boolean };

export function getTenantPage(query: SystemPageQuery) {
  const keyword = query.filters?.keyword ?? query.keyword;
  const status = query.filters?.status ?? query.status;
  const validity = query.filters?.validity;
  const params = pageParams({
    ...query,
    keyword: typeof keyword === 'string' ? keyword.trim() || undefined : undefined,
    status: typeof status === 'string' ? status || undefined : undefined,
  });
  return http.get<TenantPage, TenantPage>('/system/tenant/page', {
    params: {
      ...params,
      validity: typeof validity === 'string' ? validity || undefined : undefined,
    },
  });
}

export async function getTenant(id: string): Promise<Tenant> {
  const value = await http.get<Tenant, Tenant>(`/system/tenant/${id}`);
  if (
    value?.id !== id ||
    !value.tenantCode ||
    !value.tenantName ||
    !value.revision ||
    !['PLATFORM', 'ENTERPRISE'].includes(value.tenantType) ||
    !['ACTIVE', 'DISABLED'].includes(value.status) ||
    !/^\d+$/.test(String(value.usedAccounts))
  ) {
    throw new Error('租户资料不完整或目标已变化，请重新加载并核对服务版本。');
  }
  return value;
}

export function createTenant(input: TenantCreateInput) {
  return http.post<string, string>('/system/tenant', input);
}

export function updateTenant(input: TenantUpdateInput) {
  return http.put<void>('/system/tenant', input);
}

export function changeTenantStatus(id: string, status: string, expectedRevision: string) {
  return http.put<void>(`/system/tenant/${id}/status`, { status, expectedRevision });
}

export async function getTenantDeletion(id: string) {
  const data = await http.get<TenantDeletion, TenantDeletion>(`/system/tenant/${id}`, {
    params: { view: 'deletion' },
  });
  if (
    data?.tenantId !== id ||
    !data.tenantCode ||
    !data.tenantName ||
    !data.revision ||
    !Array.isArray(data.blockers) ||
    data.blockers.some((value) => typeof value !== 'string' || !value.trim())
  ) {
    throw new Error('未能核对租户关联，请重新加载后重试。');
  }
  return data;
}

export function deleteTenant(id: string, expectedRevision: string) {
  return http.delete<void>(`/system/tenant/${id}`, { params: { expectedRevision } });
}

export async function getTenantPackageConfig(id: string): Promise<TenantPackageConfig> {
  const response = await http.get<TenantPackageConfig>(`/system/tenant/${id}/package`);
  return response as unknown as TenantPackageConfig;
}

export function previewTenantPackage(id: string, packageId: string | null) {
  return http.post<TenantPackagePreview>(`/system/tenant/${id}/package/preview`, {
    packageId,
  }) as unknown as Promise<TenantPackagePreview>;
}

export function bindTenantPackage(
  id: string,
  packageId: string | null,
  expectedPreview: TenantPackagePreview,
) {
  return http.put<TenantPackagePreview>(`/system/tenant/${id}/package`, {
    packageId,
    expectedPreview,
  }) as unknown as Promise<TenantPackagePreview>;
}
