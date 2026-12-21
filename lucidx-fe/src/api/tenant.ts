import type {
  Tenant,
  TenantCreateInput,
  TenantPackageConfig,
  TenantPackagePreview,
  TenantUpdateInput,
  SystemPageQuery,
} from '@/types/system';
import { getPage } from './system';
import { http } from './http';

export function getTenantPage(query: SystemPageQuery) {
  return getPage<Tenant>('/system/tenant/page', query);
}

export async function getTenant(id: string): Promise<Tenant> {
  const response = await http.get<Tenant>(`/system/tenant/${id}`);
  return response as unknown as Tenant;
}

export function createTenant(input: TenantCreateInput) {
  return http.post<string>('/system/tenant', input);
}

export function updateTenant(input: TenantUpdateInput) {
  return http.put<void>('/system/tenant', input);
}

export function changeTenantStatus(id: string, status: string) {
  return http.put<void>(`/system/tenant/${id}/status`, { status });
}

export function deleteTenant(id: string) {
  return http.delete<void>(`/system/tenant/${id}`);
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

export function bindTenantPackage(id: string, packageId: string | null) {
  return http.put<TenantPackagePreview>(`/system/tenant/${id}/package`, {
    packageId,
  }) as unknown as Promise<TenantPackagePreview>;
}
