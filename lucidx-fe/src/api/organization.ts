import { http } from './http';
import { pageParams } from './system';
import type { LxTablePage, LxTableQuery } from '@/types/table';
import type {
  Department,
  DepartmentCreateInput,
  DepartmentUpdateInput,
  Organization,
  OrganizationCreateInput,
  OrganizationDirectory,
  OrganizationUpdateInput,
  Post,
  PostCreateInput,
  PostUpdateInput,
  UserMembership,
} from '@/types/organization';

function params(query: LxTableQuery) {
  return {
    ...pageParams(query),
    keyword: query.filters?.keyword,
    status: query.filters?.status,
    organizationId: query.filters?.organizationId || undefined,
  };
}

export async function getOrganizationPage(query: LxTableQuery): Promise<LxTablePage<Organization>> {
  return (await http.get('/system/organization/page', {
    params: params(query),
  })) as unknown as LxTablePage<Organization>;
}

export async function getPostPage(query: LxTableQuery): Promise<LxTablePage<Post>> {
  return (await http.get('/system/post/page', {
    params: params(query),
  })) as unknown as LxTablePage<Post>;
}

export async function getDepartmentTree(organizationId: string): Promise<Department[]> {
  return (await http.get('/system/department/tree', {
    params: { organizationId },
  })) as unknown as Department[];
}

export async function getOrganizationOptions(kind: 'department' | 'post'): Promise<Organization[]> {
  return (await http.get(`/system/${kind}/organizations`)) as unknown as Organization[];
}

export function createOrganization(input: OrganizationCreateInput) {
  return http.post<string>('/system/organization', input);
}

export function updateOrganization(input: OrganizationUpdateInput) {
  return http.put('/system/organization', input);
}

export function deleteOrganization(id: string, expectedRevision?: string) {
  return http.delete(`/system/organization/${id}`, { params: { expectedRevision } });
}

export function createDepartment(input: DepartmentCreateInput) {
  return http.post<string>('/system/department', input);
}

export function updateDepartment(input: DepartmentUpdateInput) {
  return http.put('/system/department', input);
}

export function deleteDepartment(id: string, expectedRevision?: string) {
  return http.delete(`/system/department/${id}`, { params: { expectedRevision } });
}

export function createPost(input: PostCreateInput) {
  return http.post<string>('/system/post', input);
}

export function updatePost(input: PostUpdateInput) {
  return http.put('/system/post', input);
}

export function deletePost(id: string, expectedRevision?: string) {
  return http.delete(`/system/post/${id}`, { params: { expectedRevision } });
}

export async function getMembershipDirectory(): Promise<OrganizationDirectory> {
  return (await http.get('/system/user/membership-options')) as unknown as OrganizationDirectory;
}

export async function getUserMembership(id: string): Promise<UserMembership> {
  return (await http.get(`/system/user/${id}/membership`)) as unknown as UserMembership;
}

export function replaceUserMembership(id: string, input: UserMembership) {
  return http.put(`/system/user/${id}/membership`, input);
}
