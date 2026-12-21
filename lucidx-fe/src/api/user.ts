import type {
  User,
  UserCreateInput,
  UserUpdateInput,
  UserFieldAccess,
  OidcBinding,
  OidcBindingInput,
  SystemPageQuery,
} from '@/types/system';
import { getPage } from './system';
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
  return getPage<User>('/system/user/page', query);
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

export function bindUserRoles(id: string, roleIds: string[]) {
  return http.put<void>(`/system/user/${id}/roles`, { roleIds });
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
