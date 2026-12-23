import type {
  Role,
  RoleCreateInput,
  RoleDiff,
  RoleGrantView,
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
  const keyword = query.filters?.keyword ?? query.keyword;
  const status = query.filters?.status ?? query.status;
  return getPage<Role>('/system/role/page', {
    ...query,
    keyword: typeof keyword === 'string' ? keyword.trim() || undefined : undefined,
    status: typeof status === 'string' ? status || undefined : undefined,
  });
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

function validGrantView(view: RoleGrantView, id: string): boolean {
  if (
    view?.roleId !== id ||
    typeof view.readOnly !== 'boolean' ||
    !Array.isArray(view.tree) ||
    !Array.isArray(view.selectableIds) ||
    !Array.isArray(view.resourceIds)
  )
    return false;
  const validId = (value: unknown) => typeof value === 'string' && /^[1-9]\d*$/.test(value);
  const known = new Set<string>();
  const visit = (nodes: RoleGrantView['tree']): boolean =>
    nodes.every((node) => {
      if (!validId(node?.id) || known.has(node.id)) return false;
      known.add(node.id);
      return node.children == null || (Array.isArray(node.children) && visit(node.children));
    });
  return (
    visit(view.tree) &&
    view.resourceIds.every(validId) &&
    view.selectableIds.every((value) => known.has(value)) &&
    new Set(view.resourceIds).size === view.resourceIds.length &&
    new Set(view.selectableIds).size === view.selectableIds.length
  );
}

export async function getRoleGrantView(id: string): Promise<RoleGrantView> {
  const view = await http.get<RoleGrantView, RoleGrantView>(`/system/role/${id}`, {
    params: { view: 'resources' },
  });
  if (!validGrantView(view, id)) {
    throw new Error('角色授权信息不完整，请刷新或检查 System 服务版本');
  }
  return view;
}

export function assignRoleResources(
  id: string,
  targetResourceIds: string[],
  expectedResourceIds: string[],
) {
  return http.put<number, number>(`/system/role/${id}/resources`, {
    targetResourceIds,
    expectedResourceIds,
  });
}

export function previewRoleResources(
  id: string,
  targetResourceIds: string[],
  expectedResourceIds: string[],
) {
  return http.post<RoleDiff, RoleDiff>(`/system/role/${id}/resources/preview`, {
    targetResourceIds,
    expectedResourceIds,
  });
}
