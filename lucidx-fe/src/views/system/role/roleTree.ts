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

function reconcileAncestors(nodes: Resource[], selected: Set<string>): void {
  for (const node of nodes) {
    if (!node.children?.length) continue;
    reconcileAncestors(node.children, selected);
    const allChildrenSelected = node.children.every((child) => selected.has(child.id));
    if (allChildrenSelected) selected.add(node.id);
    else selected.delete(node.id);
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

/**
 * 角色授权勾选：节点联动开启时，勾选/取消会级联子孙，并自动同步父节点状态；
 * 关闭时只切换当前节点。保存时后端仍会做写时展开，保证“看到即授权”。
 */
export function toggleRoleSelection(
  nodes: Resource[],
  current: string[],
  targetId: string,
  linked: boolean,
): string[] {
  const validIds = new Set(collectRoleNodeIds(nodes));
  const next = new Set(current.filter((id) => validIds.has(id)));
  const target = findRoleResourceNode(nodes, targetId);
  if (!target) return orderRoleSelection(nodes, next);

  if (!linked) {
    if (next.has(targetId)) next.delete(targetId);
    else next.add(targetId);
    return orderRoleSelection(nodes, next);
  }

  const subtreeIds = collectSubtreeIds(target);
  if (next.has(targetId)) {
    for (const id of subtreeIds) next.delete(id);
  } else {
    for (const id of subtreeIds) next.add(id);
  }
  reconcileAncestors(nodes, next);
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
