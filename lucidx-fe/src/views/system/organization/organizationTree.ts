import type { LxTreeNode } from '@/components/data/LxTreeSelect.vue';
import type { Department, Organization, OrganizationDirectory } from '@/types/organization';

export interface DepartmentRow extends Department {
  depth: number;
}

export function departmentIds(nodes: Department[]): string[] {
  return nodes.flatMap((node) => [node.id, ...departmentIds(node.children ?? [])]);
}

export function flattenDepartments(
  nodes: Department[],
  expanded: Set<string>,
  keyword = '',
  status = '',
): DepartmentRow[] {
  const search = keyword.trim().toLowerCase();

  function prune(items: Department[]): Department[] {
    return items.flatMap((node) => {
      const children = prune(node.children ?? []);
      const matches =
        (!search ||
          `${node.departmentCode} ${node.departmentName}`.toLowerCase().includes(search)) &&
        (!status || node.status === status);
      return matches || children.length ? [{ ...node, children }] : [];
    });
  }

  function flatten(items: Department[], depth: number): DepartmentRow[] {
    return items.flatMap((node) => [
      { ...node, depth },
      ...(search || status || expanded.has(node.id) ? flatten(node.children, depth + 1) : []),
    ]);
  }

  return flatten(prune(nodes), 0);
}

export function departmentActive(id: string, directory: OrganizationDirectory): boolean {
  return activeNode(
    id,
    new Map(directory.departments.map((node) => [node.id, node])),
    new Map(directory.organizations.map((node) => [node.id, node])),
  );
}

function activeNode(
  id: string,
  index: Map<string, Department>,
  organizations: Map<string, Organization>,
): boolean {
  let node = index.get(id);
  if (!node) return false;
  const organization = organizations.get(node.organizationId);
  if (organization?.status !== 'ACTIVE') return false;
  const seen = new Set<string>();
  while (node) {
    if (node.organizationId !== organization.id || node.status !== 'ACTIVE' || seen.has(node.id))
      return false;
    seen.add(node.id);
    if (node.parentId === '0') return true;
    node = index.get(node.parentId);
  }
  return false;
}

export function membershipTree(directory: OrganizationDirectory, selected: string[]): LxTreeNode[] {
  const index = new Map(directory.departments.map((node) => [node.id, node]));
  const organizations = new Map(directory.organizations.map((node) => [node.id, node]));
  const selectedIds = new Set(selected);
  const groups = new Map<string, Department[]>();
  directory.departments.forEach((node) => {
    const group = groups.get(node.organizationId);
    if (group) group.push(node);
    else groups.set(node.organizationId, [node]);
  });
  return directory.organizations.map((organization) => {
    const descendants = new Map<string, Department[]>();
    (groups.get(organization.id) ?? []).forEach((node) => {
      const group = descendants.get(node.parentId);
      if (group) group.push(node);
      else descendants.set(node.parentId, [node]);
    });
    const seen = new Set<string>();

    function children(parent: string): LxTreeNode[] {
      return (descendants.get(parent) ?? [])
        .filter((node) => !seen.has(node.id))
        .map((node) => {
          seen.add(node.id);
          const active = activeNode(node.id, index, organizations);
          return {
            id: node.id,
            label: `${node.departmentName}${active ? '' : '（停用）'}`,
            disabled: !active && !selectedIds.has(node.id),
            children: children(node.id),
          };
        });
    }

    return {
      id: `organization:${organization.id}`,
      label: organization.organizationName,
      disabled: true,
      children: children('0'),
    };
  });
}

export function parentOptions(
  nodes: Department[],
  editingId?: string,
): { value: string; label: string }[] {
  const options = [{ value: '0', label: '根部门' }];

  function walk(items: Department[], depth: number) {
    for (const node of items) {
      if (node.id === editingId) continue;
      options.push({
        value: node.id,
        label: `${'　'.repeat(depth)}${node.departmentName}${node.status === 'ACTIVE' ? '' : '（停用）'}`,
      });
      walk(node.children ?? [], depth + 1);
    }
  }

  walk(nodes, 0);
  return options;
}
