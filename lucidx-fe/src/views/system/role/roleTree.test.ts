import { describe, expect, it } from 'vitest';
import type { Resource } from '@/types/system';
import {
  collectDefaultRoleExpandedIds,
  collectRoleExpandableIds,
  collectRoleNodeIds,
  expandedIdsForRoleSelection,
  filterRoleResourceTree,
  roleSelectionBreakdown,
  toggleRoleSelection,
} from './roleTree';

function fixture(): Resource[] {
  return [
    {
      id: '1',
      parentId: '0',
      resourceType: 'DIR',
      scope: 'T',
      resourceCode: 'system',
      resourceName: '系统管理',
      status: 'ACTIVE',
      children: [
        {
          id: '2',
          parentId: '1',
          resourceType: 'MENU',
          scope: 'T',
          resourceCode: 'system:user:list',
          resourceName: '用户管理',
          status: 'ACTIVE',
          children: [
            {
              id: '22',
              parentId: '2',
              resourceType: 'API',
              scope: 'T',
              resourceCode: 'system:user:api:page',
              resourceName: '用户分页',
              sortNo: 1,
              status: 'ACTIVE',
            },
            {
              id: '21',
              parentId: '2',
              resourceType: 'BUTTON',
              scope: 'T',
              resourceCode: 'system:user:create',
              resourceName: '新建用户',
              sortNo: 2,
              status: 'ACTIVE',
            },
          ],
        },
        {
          id: '3',
          parentId: '1',
          resourceType: 'MENU',
          scope: 'T',
          resourceCode: 'system:role:list',
          resourceName: '角色管理',
          status: 'ACTIVE',
        },
      ],
    },
  ];
}

describe('roleTree', () => {
  it('groups children by type and exposes expansion helpers', () => {
    const tree = filterRoleResourceTree(fixture());
    expect(collectRoleNodeIds(tree)).toEqual(['1', '2', '21', '22', '3']);
    expect(collectDefaultRoleExpandedIds(tree)).toEqual(['1']);
    expect(collectRoleExpandableIds(tree)).toEqual(['1', '2']);
    expect(expandedIdsForRoleSelection(tree, ['21'])).toEqual(['1', '2']);
  });

  it('cascades selection and keeps parent state consistent when linked', () => {
    const tree = filterRoleResourceTree(fixture());

    let selected = toggleRoleSelection(tree, [], '2', true);
    expect(selected).toEqual(['2', '21', '22']);

    selected = toggleRoleSelection(tree, selected, '21', true);
    expect(selected).toEqual(['22']);

    selected = toggleRoleSelection(tree, ['3'], '2', true);
    expect(selected).toEqual(['1', '2', '21', '22', '3']);

    expect(toggleRoleSelection(tree, [], '3', false)).toEqual(['3']);
  });

  it('calculates selected resource breakdown', () => {
    expect(
      roleSelectionBreakdown(filterRoleResourceTree(fixture()), ['1', '2', '21', '22']),
    ).toEqual({ menu: 2, button: 1, api: 1, total: 4 });
  });
});
