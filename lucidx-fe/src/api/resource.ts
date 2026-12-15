import type { NavNode } from '@/types/navigation';
import type { Resource, ResourceCreateInput, ResourceUpdateInput } from '@/types/system';
import { http } from './http';

export async function getNavigation(): Promise<NavNode[]> {
  const response = await http.get<NavNode[]>('/system/resource/nav');
  return response as unknown as NavNode[];
}

export async function getResourceTree(): Promise<Resource[]> {
  const response = await http.get<Resource[]>('/system/resource/tree');
  return response as unknown as Resource[];
}

export function createResource(input: ResourceCreateInput) {
  return http.post<string>('/system/resource', input);
}

export function updateResource(input: ResourceUpdateInput) {
  return http.put<void>('/system/resource', input);
}

export function deleteResource(id: string) {
  return http.delete<void>(`/system/resource/${id}`);
}
