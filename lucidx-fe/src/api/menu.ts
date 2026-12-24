import type { NavNode } from '@/types/navigation';
import type { Resource, ResourceCreateInput, ResourceUpdateInput } from '@/types/system';
import { http } from './http';

export async function getNavigation(): Promise<NavNode[]> {
  const response = await http.get<NavNode[]>('/system/menu/nav');
  return response as unknown as NavNode[];
}

export async function getMenuTree(): Promise<Resource[]> {
  const response = await http.get<Resource[]>('/system/menu/tree');
  return response as unknown as Resource[];
}

export function createMenu(input: ResourceCreateInput) {
  return http.post<string, string>('/system/menu', input);
}

export function updateMenu(input: ResourceUpdateInput) {
  return http.put<void>('/system/menu', input);
}

export function deleteMenu(id: string, revision?: string) {
  const query = revision ? `?expectedRevision=${encodeURIComponent(revision)}` : '';
  return http.delete<void>(`/system/menu/${id}${query}`);
}
