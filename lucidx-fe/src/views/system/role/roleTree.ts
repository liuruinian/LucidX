import type { Resource } from '@/types/system';

export const ROLE_RESOURCE_TYPE_LABELS: Record<Resource['resourceType'], string> = {
  DIR: '目录',
  MENU: '菜单',
  BUTTON: '按钮',
  API: '接口',
};

const TYPE_ORDER: Record<Resource['resourceType'], number> = {
  DIR: 0,
  MENU: 1,
  BUTTON: 2,
  API: 3,
};

function compareResources(left: Resource, right: Resource): number {
  const typeDiff = TYPE_ORDER[left.resourceType] - TYPE_ORDER[right.resourceType];
  if (typeDiff !== 0) return typeDiff;
  const sortDiff = (left.sortNo ?? 0) - (right.sortNo ?? 0);
  if (sortDiff !== 0) return sortDiff;
  return left.id.localeCompare(right.id, undefined, { numeric: true });
}

/** 角色授权树：保留全部资源类型，同级按目录/菜单/按钮/接口分组并按 sortNo 排序 */
export function filterRoleResourceTree(nodes: Resource[]): Resource[] {
  return nodes
    .map((node) => {
      const children = node.children ? filterRoleResourceTree(node.children) : [];
      return { ...node, children: children.length ? children : undefined };
    })
    .sort(compareResources);
}

export function collectRoleNodeIds(nodes: Resource[]): string[] {
  const ids: string[] = [];
  const walk = (list: Resource[]) => {
    for (const node of list) {
      ids.push(node.id);
      if (node.children?.length) walk(node.children);
    }
  };
  walk(nodes);
  return ids;
}

export function collectRoleExpandableIds(nodes: Resource[]): string[] {
  const ids: string[] = [];
  const walk = (list: Resource[]) => {
    for (const node of list) {
      if (node.children?.length) {
        ids.push(node.id);
        walk(node.children);
      }
    }
  };
  walk(nodes);
  return ids;
}

export function collectDefaultRoleExpandedIds(nodes: Resource[]): string[] {
  const ids: string[] = [];
  const walk = (list: Resource[]) => {
    for (const node of list) {
      if (node.resourceType === 'DIR' && node.children?.length) ids.push(node.id);
      if (node.children?.length) walk(node.children);
    }
  };
  walk(nodes);
  return ids;
}

export function findRoleResourceNode(nodes: Resource[], id: string): Resource | undefined {
  for (const node of nodes) {
    if (node.id === id) return node;
    if (node.children?.length) {
      const found = findRoleResourceNode(node.children, id);
      if (found) return found;
    }
  }
  return undefined;
}

function collectSubtreeIds(node: Resource): string[] {
  const ids = [node.id];
  for (const child of node.children ?? []) ids.push(...collectSubtreeIds(child));
  return ids;
}

/** 父级可能自身持有权限，半选只是一种显示状态，勾选子项不能改写祖先授权。 */
function toggleBranch(
  nodes: Resource[],
  targetId: string,
  selected: Set<string>,
  allowed: Set<string>,
) {
  const target = findRoleResourceNode(nodes, targetId);
  if (!target) return;
  const ids = collectSubtreeIds(target).filter((id) => allowed.has(id));
  const remove = ids.every((id) => selected.has(id));
  for (const id of ids) {
    if (remove) selected.delete(id);
    else selected.add(id);
  }
}

export function orderRoleSelection(nodes: Resource[], selected: Set<string>): string[] {
  const ordered: string[] = [];
  const walk = (list: Resource[]) => {
    for (const node of list) {
      if (selected.has(node.id)) ordered.push(node.id);
      if (node.children?.length) walk(node.children);
    }
  };
  walk(nodes);
  return ordered;
}

/** 联动只作用于本次操作，提交的集合与页面勾选逐项一致。 */
export function toggleRoleSelection(
  nodes: Resource[],
  current: string[],
  targetId: string,
  linked: boolean,
  allowed = new Set(collectRoleNodeIds(nodes)),
): string[] {
  const next = new Set(current.filter((id) => allowed.has(id)));
  if (linked) toggleBranch(nodes, targetId, next, allowed);
  else if (allowed.has(targetId)) {
    if (next.has(targetId)) next.delete(targetId);
    else next.add(targetId);
  }
  return orderRoleSelection(nodes, next);
}

export function selectableRoleIds(nodes: Resource[], resourceIds: string[]): string[] {
  const validIds = new Set(collectRoleNodeIds(nodes));
  const selected = new Set(resourceIds.filter((id) => validIds.has(id)));
  return orderRoleSelection(nodes, selected);
}

export function expandedIdsForRoleSelection(nodes: Resource[], selectedIds: string[]): string[] {
  const selected = new Set(selectedIds);
  const expanded = new Set(collectDefaultRoleExpandedIds(nodes));
  const walk = (list: Resource[], ancestors: string[]) => {
    for (const node of list) {
      if (selected.has(node.id)) {
        for (const ancestorId of ancestors) expanded.add(ancestorId);
      }
      if (node.children?.length) walk(node.children, [...ancestors, node.id]);
    }
  };
  walk(nodes, []);
  return collectRoleExpandableIds(nodes).filter((id) => expanded.has(id));
}

export interface RoleSelectionBreakdown {
  menu: number;
  button: number;
  api: number;
  total: number;
}

export function roleSelectionBreakdown(
  nodes: Resource[],
  selectedIds: string[],
): RoleSelectionBreakdown {
  const selected = new Set(selectedIds);
  const result: RoleSelectionBreakdown = { menu: 0, button: 0, api: 0, total: 0 };
  const walk = (list: Resource[]) => {
    for (const node of list) {
      if (selected.has(node.id)) {
        result.total += 1;
        if (node.resourceType === 'DIR' || node.resourceType === 'MENU') result.menu += 1;
        else if (node.resourceType === 'BUTTON') result.button += 1;
        else result.api += 1;
      }
      if (node.children?.length) walk(node.children);
    }
  };
  walk(nodes);
  return result;
}

export function searchRoleResources(
  nodes: Resource[],
  keyword: string,
  selected?: Set<string>,
): Resource[] {
  const query = keyword.trim().toLowerCase();
  if (!query && !selected) return nodes;
  return nodes.flatMap((node) => {
    const matched =
      (!selected || selected.has(node.id)) &&
      [node.resourceName, node.resourceCode, node.perms, node.routePath, node.apiPattern].some(
        (text) => text?.toLowerCase().includes(query),
      );
    const children = searchRoleResources(node.children ?? [], query, selected);
    return matched || children.length ? [{ ...node, children }] : [];
  });
}

export function roleGrantStats(nodes: Resource[], selected: Set<string>, allowed: Set<string>) {
  const stats = new Map<string, { selected: number; total: number }>();
  function visit(node: Resource) {
    const stat = { selected: selected.has(node.id) ? 1 : 0, total: allowed.has(node.id) ? 1 : 0 };
    for (const child of node.children ?? []) {
      const nested = visit(child);
      stat.selected += nested.selected;
      stat.total += nested.total;
    }
    stats.set(node.id, stat);
    return stat;
  }
  nodes.forEach(visit);
  return stats;
}
