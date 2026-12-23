import type { Resource } from '@/types/system';

export const ROOT_PARENT_ID = '0';

export const RESOURCE_TYPE_LABELS: Record<Resource['resourceType'], string> = {
  DIR: '目录',
  MENU: '菜单',
  BUTTON: '按钮',
  API: '接口',
};

export const RESOURCE_TYPE_OPTIONS = [
  { value: 'DIR', label: '目录（DIR）' },
  { value: 'MENU', label: '菜单（MENU）' },
  { value: 'BUTTON', label: '按钮（BUTTON）' },
  { value: 'API', label: '接口（API）' },
];

export const RESOURCE_SCOPE_OPTIONS = [
  { value: 'T', label: '租户可用（T）' },
  { value: 'P', label: '平台专属（P）' },
];

export const RESOURCE_SCOPE_LABELS: Record<Resource['scope'], string> = {
  T: '租户',
  P: '平台',
};

export const RESOURCE_STATUS_OPTIONS = [
  { value: 'ACTIVE', label: '启用' },
  { value: 'DISABLED', label: '停用' },
];

export const HTTP_METHOD_OPTIONS = ['GET', 'POST', 'PUT', 'DELETE', 'PATCH'];

export interface ResourceFilterState {
  keyword: string;
  type: string;
  status: string;
}

export interface ResourceRow extends Resource {
  depth: number;
  hasChildren: boolean;
  /** 当前筛选条件下自身是否命中；无筛选时恒为 true */
  matched: boolean;
  /** 筛选时因后代命中而保留的祖先上下文行 */
  context: boolean;
}

export interface ResourceTreeView {
  rows: ResourceRow[];
  matchedCount: number;
  totalCount: number;
  filterActive: boolean;
}

export interface ResourceParentOption {
  value: string;
  label: string;
  kind: 'ROOT' | 'DIR' | 'MENU';
  scope?: Resource['scope'];
}

export interface HighlightPart {
  text: string;
  match: boolean;
}

export function emptyResourceFilter(): ResourceFilterState {
  return { keyword: '', type: '', status: '' };
}

export function hasChildren(resource: Resource): boolean {
  return Boolean(resource.children?.length);
}

export function isResourceFilterActive(filter: ResourceFilterState): boolean {
  return Boolean(filter.keyword.trim() || filter.type || filter.status);
}

export function countResources(nodes: Resource[]): number {
  return nodes.reduce((total, node) => total + 1 + countResources(node.children ?? []), 0);
}

export function matchesKeyword(resource: Resource, keyword: string): boolean {
  const query = keyword.trim().toLowerCase();
  if (!query) return true;
  return [
    resource.resourceName,
    resource.resourceCode,
    resource.perms,
    resource.routePath,
    resource.component,
    resource.httpMethod,
    resource.apiPattern,
  ].some((value) => (value ?? '').toLowerCase().includes(query));
}

export function matchesResource(resource: Resource, filter: ResourceFilterState): boolean {
  return (
    matchesKeyword(resource, filter.keyword) &&
    (!filter.type || resource.resourceType === filter.type) &&
    (!filter.status || resource.status === filter.status)
  );
}

export function collectDefaultExpandedIds(nodes: Resource[]): Set<string> {
  const ids = new Set<string>();
  const walk = (list: Resource[]) => {
    for (const node of list) {
      if (node.resourceType === 'DIR' && hasChildren(node)) ids.add(node.id);
      if (node.children?.length) walk(node.children);
    }
  };
  walk(nodes);
  return ids;
}

export function collectExpandableIds(nodes: Resource[]): string[] {
  const ids: string[] = [];
  const walk = (list: Resource[]) => {
    for (const node of list) {
      if (hasChildren(node)) ids.push(node.id);
      if (node.children?.length) walk(node.children);
    }
  };
  walk(nodes);
  return ids;
}

export function findResourceById(nodes: Resource[], id: string): Resource | undefined {
  for (const node of nodes) {
    if (node.id === id) return node;
    if (node.children?.length) {
      const found = findResourceById(node.children, id);
      if (found) return found;
    }
  }
  return undefined;
}

/** 返回从根到目标节点的 id 路径（含目标自身）；找不到返回空数组 */
export function findPathIds(nodes: Resource[], targetId: string): string[] {
  const path: string[] = [];

  const walk = (list: Resource[]): boolean => {
    for (const node of list) {
      path.push(node.id);
      if (node.id === targetId) return true;
      if (node.children?.length && walk(node.children)) return true;
      path.pop();
    }
    return false;
  };

  return walk(nodes) ? path : [];
}

export function defaultTypeForParent(kind: ResourceParentOption['kind']): Resource['resourceType'] {
  if (kind === 'MENU') return 'BUTTON';
  return kind === 'DIR' ? 'MENU' : 'DIR';
}

export function buildParentOptions(nodes: Resource[]): ResourceParentOption[] {
  const options: ResourceParentOption[] = [
    { value: ROOT_PARENT_ID, label: '根节点', kind: 'ROOT' },
  ];

  const walk = (list: Resource[], ancestors: string[]) => {
    for (const node of list) {
      const path = [...ancestors, node.resourceName];
      if (node.resourceType === 'DIR' || node.resourceType === 'MENU') {
        options.push({
          value: node.id,
          label: path.join(' / '),
          kind: node.resourceType,
          scope: node.scope,
        });
      }
      if (node.children?.length) walk(node.children, path);
    }
  };

  walk(nodes, []);
  return options;
}

export function resourcePathLabel(nodes: Resource[], id: string | undefined): string {
  if (!id || id === ROOT_PARENT_ID) return '根节点';
  const path = findPathLabel(nodes, id);
  return path || '根节点';
}

function findPathLabel(nodes: Resource[], targetId: string, ancestors: string[] = []): string {
  for (const node of nodes) {
    const path = [...ancestors, node.resourceName];
    if (node.id === targetId) return path.join(' / ');
    if (node.children?.length) {
      const found = findPathLabel(node.children, targetId, path);
      if (found) return found;
    }
  }
  return '';
}

export function highlightParts(text: string, keyword: string): HighlightPart[] {
  const query = keyword.trim();
  if (!query || !text) return [{ text, match: false }];

  const lowerText = text.toLowerCase();
  const lowerQuery = query.toLowerCase();
  const parts: HighlightPart[] = [];
  let start = 0;
  let index = lowerText.indexOf(lowerQuery);

  while (index !== -1) {
    if (index > start) parts.push({ text: text.slice(start, index), match: false });
    parts.push({ text: text.slice(index, index + query.length), match: true });
    start = index + query.length;
    index = lowerText.indexOf(lowerQuery, start);
  }

  if (start < text.length) parts.push({ text: text.slice(start), match: false });
  return parts;
}

export function visibleResourceRows(
  nodes: Resource[],
  expandedIds: Set<string>,
  filter: ResourceFilterState,
): ResourceTreeView {
  const totalCount = countResources(nodes);
  const filterActive = isResourceFilterActive(filter);

  if (!filterActive) {
    return {
      rows: flattenExpanded(nodes, expandedIds, 0),
      matchedCount: totalCount,
      totalCount,
      filterActive,
    };
  }

  const counter = { matched: 0 };
  const rows = filterPruned(nodes, filter, 0, counter);
  return { rows, matchedCount: counter.matched, totalCount, filterActive };
}

function flattenExpanded(
  nodes: Resource[],
  expandedIds: Set<string>,
  depth: number,
): ResourceRow[] {
  const rows: ResourceRow[] = [];
  for (const node of nodes) {
    const expandable = hasChildren(node);
    const nextChildren = expandable && expandedIds.has(node.id) ? (node.children ?? []) : [];
    rows.push({
      ...node,
      depth,
      hasChildren: expandable,
      matched: true,
      context: false,
    });
    if (nextChildren.length) {
      rows.push(...flattenExpanded(nextChildren, expandedIds, depth + 1));
    }
  }
  return rows;
}

function filterPruned(
  nodes: Resource[],
  filter: ResourceFilterState,
  depth: number,
  counter: { matched: number },
): ResourceRow[] {
  const rows: ResourceRow[] = [];
  for (const node of nodes) {
    const selfMatched = matchesResource(node, filter);
    const childRows = node.children?.length
      ? filterPruned(node.children, filter, depth + 1, counter)
      : [];
    if (!selfMatched && childRows.length === 0) continue;
    if (selfMatched) counter.matched += 1;
    rows.push({
      ...node,
      depth,
      hasChildren: hasChildren(node),
      matched: selfMatched,
      context: !selfMatched,
    });
    rows.push(...childRows);
  }
  return rows;
}
