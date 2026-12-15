import type { User, UserCreateInput, UserUpdateInput, SystemPageQuery } from '@/types/system';
import { getPage } from './system';
import { http } from './http';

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
