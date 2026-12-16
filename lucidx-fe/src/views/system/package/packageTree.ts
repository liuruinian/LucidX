import type { Resource } from '@/types/system';

export interface PackagePreviewNode {
  id: string;
  label: string;
  resourceType?: Resource['resourceType'];
  children?: PackagePreviewNode[];
}

export const PACKAGE_RESOURCE_TYPE_LABELS: Record<Resource['resourceType'], string> = {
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

/** 产品包可选树：展示全部企业可用资源（DIR / MENU / BUTTON / API）；同级按目录/菜单/按钮/接口分组；平台专属资源及其子树不进入套餐选择 */
export function filterPackageTree(nodes: Resource[]): Resource[] {
  const result: Resource[] = [];
  for (const node of nodes) {
    if (node.scope !== 'T') continue;
    const children = node.children ? filterPackageTree(node.children) : [];
    result.push({ ...node, children: children.length ? children : undefined });
  }
  return result.sort(compareResources);
}

export function collectPackageNodeIds(nodes: Resource[]): string[] {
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

export function collectPackageExpandableIds(nodes: Resource[]): string[] {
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

export function findPackageNode(nodes: Resource[], id: string): Resource | undefined {
  for (const node of nodes) {
    if (node.id === id) return node;
    if (node.children?.length) {
      const found = findPackageNode(node.children, id);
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

export function orderSelection(nodes: Resource[], selected: Set<string>): string[] {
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
 * 勾选联动：节点联动开启时，勾选/取消目录会级联子孙，并在所有子节点选中时自动勾选父节点；
 * 关闭时只切换当前节点。
 */
export function togglePackageSelection(
  nodes: Resource[],
  current: string[],
  targetId: string,
  linked: boolean,
): string[] {
  const validIds = new Set(collectPackageNodeIds(nodes));
  const next = new Set(current.filter((id) => validIds.has(id)));
  const target = findPackageNode(nodes, targetId);
  if (!target) return orderSelection(nodes, next);

  if (!linked) {
    if (next.has(targetId)) next.delete(targetId);
    else next.add(targetId);
    return orderSelection(nodes, next);
  }

  const subtreeIds = collectSubtreeIds(target);
  if (next.has(targetId)) {
    for (const id of subtreeIds) next.delete(id);
  } else {
    for (const id of subtreeIds) next.add(id);
  }
  reconcileAncestors(nodes, next);
  return orderSelection(nodes, next);
}

/** 把后端资源快照映射为产品包树上的可勾选资源集合（DIR/MENU/BUTTON/API） */
export function selectableIdsFromResources(nodes: Resource[], resourceIds: string[]): string[] {
  const validIds = new Set(collectPackageNodeIds(nodes));
  const selected = new Set(resourceIds.filter((id) => validIds.has(id)));
  return orderSelection(nodes, selected);
}

/** 租户产品包配置弹窗的只读预览：按套餐快照展示资源，并补全祖先目录作为路径上下文 */
export function buildPackagePreviewTree(
  resources: Resource[],
  resourceIds: string[],
): PackagePreviewNode[] {
  const selected = new Set(resourceIds);
  const walk = (list: Resource[]): PackagePreviewNode[] => {
    const result: PackagePreviewNode[] = [];
    for (const node of list) {
      const children = node.children ? walk(node.children) : [];
      if (selected.has(node.id) || children.length > 0) {
        result.push({
          id: node.id,
          label: node.resourceName,
          resourceType: node.resourceType,
          children: children.length ? children : undefined,
        });
      }
    }
    return result;
  };
  return walk(filterPackageTree(resources));
}

export function collectPreviewExpandableIds(nodes: PackagePreviewNode[]): string[] {
  const ids: string[] = [];
  const walk = (list: PackagePreviewNode[]) => {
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

export function collectPreviewDefaultExpandedIds(nodes: PackagePreviewNode[]): string[] {
  const ids: string[] = [];
  const walk = (list: PackagePreviewNode[]) => {
    for (const node of list) {
      if (node.resourceType === 'DIR' && node.children?.length) ids.push(node.id);
      if (node.children?.length) walk(node.children);
    }
  };
  walk(nodes);
  return ids;
}

export function countPackageNodes(nodes: Resource[]): number {
  return collectPackageNodeIds(nodes).length;
}

/** 默认只展开目录，折叠菜单下的按钮/接口列表，避免一打开就是几十行 */
export function collectDefaultExpandedIds(nodes: Resource[]): string[] {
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

/** 编辑已有产品包时：在默认展开基础上，自动展开包含已选资源的祖先路径 */
export function expandedIdsForSelection(nodes: Resource[], selectedIds: string[]): string[] {
  const selected = new Set(selectedIds);
  const expanded = new Set(collectDefaultExpandedIds(nodes));
  const walk = (list: Resource[], ancestors: string[]) => {
    for (const node of list) {
      if (selected.has(node.id)) {
        for (const ancestorId of ancestors) expanded.add(ancestorId);
      }
      if (node.children?.length) walk(node.children, [...ancestors, node.id]);
    }
  };
  walk(nodes, []);
  return collectPackageExpandableIds(nodes).filter((id) => expanded.has(id));
}

export interface SelectionBreakdown {
  menu: number;
  button: number;
  api: number;
  total: number;
}

export function selectionBreakdown(nodes: Resource[], selectedIds: string[]): SelectionBreakdown {
  const selected = new Set(selectedIds);
  const result: SelectionBreakdown = { menu: 0, button: 0, api: 0, total: 0 };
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
