import { describe, expect, it } from 'vitest';
import type { Resource } from '@/types/system';
import {
  buildParentOptions,
  collectDefaultExpandedIds,
  collectExpandableIds,
  countResources,
  defaultTypeForParent,
  emptyResourceFilter,
  findPathIds,
  highlightParts,
  matchesKeyword,
  resourcePathLabel,
  visibleResourceRows,
} from './menuTree';

function fixture(): Resource[] {
  return [
    {
      id: '1',
      parentId: '0',
      resourceType: 'DIR',
      scope: 'T',
      resourceCode: 'system',
      resourceName: '系统管理',
      routePath: '/system',
      status: 'ACTIVE',
      children: [
        {
          id: '2',
          parentId: '1',
          resourceType: 'MENU',
          scope: 'P',
          resourceCode: 'system:tenant:list',
          resourceName: '租户管理',
          perms: 'system:tenant:list',
          routePath: '/system/tenant',
          component: 'system/tenant/index',
          status: 'ACTIVE',
          children: [
            {
              id: '21',
              parentId: '2',
              resourceType: 'BUTTON',
              scope: 'P',
              resourceCode: 'system:tenant:create',
              resourceName: '新建租户',
              perms: 'system:tenant:create',
              status: 'DISABLED',
            },
            {
              id: '22',
              parentId: '2',
              resourceType: 'API',
              scope: 'P',
              resourceCode: 'system:tenant:api:page',
              resourceName: '租户分页',
              perms: 'system:tenant:list',
              httpMethod: 'GET',
              apiPattern: '/system/tenant/page',
              status: 'ACTIVE',
            },
          ],
        },
        {
          id: '3',
          parentId: '1',
          resourceType: 'MENU',
          scope: 'T',
          resourceCode: 'system:user:list',
          resourceName: '用户管理',
          perms: 'system:user:list',
          routePath: '/system/user',
          component: 'system/user/index',
          status: 'ACTIVE',
          children: [
            {
              id: '31',
              parentId: '3',
              resourceType: 'API',
              scope: 'T',
              resourceCode: 'system:user:api:page',
              resourceName: '用户分页',
              perms: 'system:user:list',
              httpMethod: 'GET',
              apiPattern: '/system/user/page',
              status: 'ACTIVE',
            },
          ],
        },
      ],
    },
  ];
}

describe('menuTree helpers', () => {
  it('defaults to expanding directories while collapsing menus', () => {
    const tree = fixture();
    const expanded = collectDefaultExpandedIds(tree);
    expect([...expanded]).toEqual(['1']);

    const view = visibleResourceRows(tree, expanded, emptyResourceFilter());
    expect(view.rows.map((row) => row.id)).toEqual(['1', '2', '3']);
    expect(view.rows.map((row) => row.depth)).toEqual([0, 1, 1]);
    expect(view.totalCount).toBe(6);
    expect(view.matchedCount).toBe(6);
    expect(view.filterActive).toBe(false);
  });

  it('expands children when parent id is in expanded set', () => {
    const view = visibleResourceRows(fixture(), new Set(['1', '2']), emptyResourceFilter());
    expect(view.rows.map((row) => row.id)).toEqual(['1', '2', '21', '22', '3']);
    expect(view.rows.find((row) => row.id === '21')?.hasChildren).toBe(false);
  });

  it('keeps ancestors as context and counts only matched nodes', () => {
    const view = visibleResourceRows(fixture(), new Set(), {
      keyword: '分页',
      type: '',
      status: '',
    });

    expect(view.filterActive).toBe(true);
    expect(view.matchedCount).toBe(2);
    expect(view.rows.map((row) => row.id)).toEqual(['1', '2', '22', '3', '31']);
    expect(view.rows.find((row) => row.id === '1')?.context).toBe(true);
    expect(view.rows.find((row) => row.id === '22')?.matched).toBe(true);
  });

  it('filters by type and status while preserving ancestor context', () => {
    const apiView = visibleResourceRows(fixture(), new Set(), {
      keyword: '',
      type: 'API',
      status: '',
    });
    expect(apiView.matchedCount).toBe(2);
    expect(apiView.rows.map((row) => row.id)).toEqual(['1', '2', '22', '3', '31']);

    const disabledView = visibleResourceRows(fixture(), new Set(), {
      keyword: '',
      type: '',
      status: 'DISABLED',
    });
    expect(disabledView.matchedCount).toBe(1);
    expect(disabledView.rows.map((row) => row.id)).toEqual(['1', '2', '21']);
  });

  it('searches name, code, perms, route, component, method and api pattern', () => {
    const [root] = fixture();
    const menu = root.children?.[0] as Resource;
    const api = menu.children?.[1] as Resource;

    expect(matchesKeyword(root, '系统')).toBe(true);
    expect(matchesKeyword(menu, 'tenant:list')).toBe(true);
    expect(matchesKeyword(menu, 'tenant/index')).toBe(true);
    expect(matchesKeyword(menu, '/system/tenant')).toBe(true);
    expect(matchesKeyword(api, 'get')).toBe(true);
    expect(matchesKeyword(api, '/tenant/page')).toBe(true);
    expect(matchesKeyword(menu, '不存在')).toBe(false);
  });

  it('builds parent options only from dirs and menus with path labels', () => {
    expect(buildParentOptions(fixture())).toEqual([
      { value: '0', label: '根节点', kind: 'ROOT' },
      { value: '1', label: '系统管理', kind: 'DIR', scope: 'T' },
      { value: '2', label: '系统管理 / 租户管理', kind: 'MENU', scope: 'P' },
      { value: '3', label: '系统管理 / 用户管理', kind: 'MENU', scope: 'T' },
    ]);
    expect(resourcePathLabel(fixture(), '2')).toBe('系统管理 / 租户管理');
    expect(resourcePathLabel(fixture(), '0')).toBe('根节点');
  });

  it('collects expandable ids, paths and default child types', () => {
    const tree = fixture();
    expect(collectExpandableIds(tree).sort()).toEqual(['1', '2', '3']);
    expect(findPathIds(tree, '22')).toEqual(['1', '2', '22']);
    expect(findPathIds(tree, '999')).toEqual([]);
    expect(countResources(tree)).toBe(6);
    expect(buildParentOptions(tree).map((option) => defaultTypeForParent(option.kind))).toEqual([
      'DIR',
      'MENU',
      'BUTTON',
      'BUTTON',
    ]);
  });

  it('splits highlight segments case-insensitively', () => {
    expect(highlightParts('System 管理 system', 'SYSTEM')).toEqual([
      { text: 'System', match: true },
      { text: ' 管理 ', match: false },
      { text: 'system', match: true },
    ]);
    expect(highlightParts('菜单管理', '')).toEqual([{ text: '菜单管理', match: false }]);
  });
});
