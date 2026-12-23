import type {
  User,
  UserCreateInput,
  UserUpdateInput,
  UserFieldAccess,
  UserRoles,
  OidcBinding,
  OidcBindingInput,
  SystemPageQuery,
} from '@/types/system';
import type { LxTablePage } from '@/types/table';
import { pageParams } from './system';
import { http } from './http';

export async function getUserFieldPolicy(
  operation: 'system:user:create' | 'system:user:update',
): Promise<UserFieldAccess> {
  return (await http.get('/system/user/field-policy', {
    params: { operation },
  })) as unknown as UserFieldAccess;
}

export async function exportUsers(keyword: string, status: string): Promise<Blob> {
  const result = (await http.get('/system/user/export', {
    params: { keyword, status },
    responseType: 'blob',
  })) as unknown as Blob;
  if (result.type.includes('json')) {
    const error = JSON.parse(await result.text()) as { msg?: string };
    throw new Error(error.msg ?? '用户导出失败，请重试');
  }
  return result;
}

export function getUserPage(query: SystemPageQuery) {
  const keyword = query.filters?.keyword ?? query.keyword;
  const status = query.filters?.status ?? query.status;
  const params = pageParams({
    ...query,
    keyword: typeof keyword === 'string' ? keyword.trim() || undefined : undefined,
    status: typeof status === 'string' ? status || undefined : undefined,
  });
  return http.get<UserPage, UserPage>('/system/user/page', { params });
}

export interface UserPage extends LxTablePage<User> {
  readOnly?: boolean;
  usedAccounts?: number | string | null;
  maxUsers?: number | null;
}

export async function getUser(id: string): Promise<User> {
  const response = await http.get<User>(`/system/user/${id}`);
  return response as unknown as User;
}

export function createUser(input: UserCreateInput) {
  return http.post<string>('/system/user', input);
}

export function updateUser(input: UserUpdateInput) {
  return http.put<void>('/system/user', input);
}

export function resetUserPassword(id: string, password: string) {
  return http.put<void>(`/system/user/${id}/password`, { password });
}

export async function getUserRoleBindings(id: string): Promise<UserRoles> {
  const view = await http.get<UserRoles, UserRoles>(`/system/user/${id}`, {
    params: { view: 'roles' },
  });
  if (
    view?.userId !== id ||
    typeof view.readOnly !== 'boolean' ||
    !Array.isArray(view.roles) ||
    view.roles.some(
      (role) =>
        typeof role?.id !== 'string' ||
        !/^[1-9]\d*$/.test(role.id) ||
        !role.roleCode ||
        !role.roleName ||
        !['ACTIVE', 'DISABLED'].includes(role.status),
    ) ||
    new Set(view.roles.map((role) => role.id)).size !== view.roles.length
  ) {
    throw new Error('角色绑定信息不完整，请重新加载或检查 System 服务版本');
  }
  return view;
}

export function bindUserRoles(id: string, roleIds: string[], expectedRoleIds: string[]) {
  return http.put<void>(`/system/user/${id}/roles`, { roleIds, expectedRoleIds });
}

export function deleteUser(id: string) {
  return http.delete<void>(`/system/user/${id}`);
}

export async function getUserOidcBindings(id: string): Promise<OidcBinding[]> {
  return (await http.get(`/system/user/${id}/oidc-bindings`)) as unknown as OidcBinding[];
}

export function bindUserOidc(id: string, input: OidcBindingInput) {
  return http.post<void>(`/system/user/${id}/oidc-bindings`, input);
}

export function unbindUserOidc(id: string, issuer: string, subject: string) {
  return http.delete<void>(`/system/user/${id}/oidc-bindings`, { params: { issuer, subject } });
}
