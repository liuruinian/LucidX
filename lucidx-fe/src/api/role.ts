import type {
  Role,
  RoleCreateInput,
  RoleDiff,
  RoleUpdateInput,
  SystemPageQuery,
} from '@/types/system';
import type { OrganizationDirectory } from '@/types/organization';
import { getPage } from './system';
import { http } from './http';

export async function getRoleScopeOptions(): Promise<OrganizationDirectory> {
  return (await http.get('/system/role/scope-options')) as unknown as OrganizationDirectory;
}

export function getRolePage(query: SystemPageQuery) {
  return getPage<Role>('/system/role/page', query);
}

export async function getRole(id: string): Promise<Role> {
  const response = await http.get<Role>(`/system/role/${id}`);
  return response as unknown as Role;
}

export function createRole(input: RoleCreateInput) {
  return http.post<string>('/system/role', input);
}

export function updateRole(input: RoleUpdateInput) {
  return http.put<void>('/system/role', input);
}

export function deleteRole(id: string) {
  return http.delete<void>(`/system/role/${id}`);
}

export function assignRoleResources(id: string, resourceIds: string[]) {
  return http.put<number>(`/system/role/${id}/resources`, { resourceIds });
}

export async function previewRoleResources(id: string, resourceIds: string[]): Promise<RoleDiff> {
  const response = await http.post<RoleDiff>(`/system/role/${id}/resources/preview`, {
    resourceIds,
  });
  return response as unknown as RoleDiff;
}
