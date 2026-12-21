import { describe, expect, it } from 'vitest';
import type { Resource } from '@/types/system';
import {
  buildPackagePreviewTree,
  collectDefaultExpandedIds,
  collectPackageNodeIds,
  collectPreviewDefaultExpandedIds,
  collectPreviewExpandableIds,
  expandedIdsForSelection,
  filterPackageTree,
  selectableIdsFromResources,
  selectionBreakdown,
  togglePackageSelection,
} from './packageTree';

function fixture(): Resource[] {
  return [
    {
      id: '1000',
      parentId: '0',
      resourceType: 'DIR',
      scope: 'T',
      resourceCode: 'system',
      resourceName: '系统管理',
      status: 'ACTIVE',
      children: [
        {
          id: '1100',
          parentId: '1000',
          resourceType: 'MENU',
          scope: 'P',
          resourceCode: 'system:tenant:list',
          resourceName: '租户管理',
          status: 'ACTIVE',
          children: [
            {
              id: '1101',
              parentId: '1100',
              resourceType: 'BUTTON',
              scope: 'P',
              resourceCode: 'system:tenant:create',
              resourceName: '新建租户',
              status: 'ACTIVE',
            },
          ],
        },
        {
          id: '1200',
          parentId: '1000',
          resourceType: 'MENU',
          scope: 'T',
          resourceCode: 'system:user:list',
          resourceName: '用户管理',
          status: 'ACTIVE',
          children: [
            {
              id: '1201',
              parentId: '1200',
              resourceType: 'BUTTON',
              scope: 'T',
              resourceCode: 'system:user:create',
              resourceName: '新建用户',
              status: 'ACTIVE',
            },
            {
              id: '1810',
              parentId: '1200',
              resourceType: 'API',
              scope: 'T',
              resourceCode: 'system:user:api:page',
              resourceName: '用户分页',
              status: 'ACTIVE',
            },
          ],
        },
        {
          id: '1300',
          parentId: '1000',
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

describe('packageTree', () => {
  it('keeps tenant scope DIR/MENU/BUTTON/API and filters platform-only subtrees', () => {
    const tree = filterPackageTree(fixture());

    expect(tree).toHaveLength(1);
    expect(tree[0].id).toBe('1000');
    expect(collectPackageNodeIds(tree)).toEqual(['1000', '1200', '1201', '1810', '1300']);
    const userMenu = tree[0].children?.[0];
    expect(userMenu?.resourceType).toBe('MENU');
    expect(userMenu?.children?.map((child) => child.resourceType)).toEqual(['BUTTON', 'API']);
    expect(tree[0].children?.every((child) => child.scope === 'T')).toBe(true);
  });

  it('cascades directory/menu selection and supports independently toggling buttons and APIs', () => {
    const tree = filterPackageTree(fixture());

    let selected = togglePackageSelection(tree, [], '1000', true);
    expect(selected).toEqual(['1000', '1200', '1201', '1810', '1300']);

    // 取消单个按钮：菜单与目录联动取消，其他子节点保持选中
    selected = togglePackageSelection(tree, selected, '1201', true);
    expect(selected).toEqual(['1810', '1300']);

    // 关闭联动：只切换当前节点
    selected = togglePackageSelection(tree, [], '1300', false);
    expect(selected).toEqual(['1300']);
  });

  it('defaults to expanded directories with collapsed menus and expands selected paths on edit', () => {
    const tree = filterPackageTree(fixture());

    expect(collectDefaultExpandedIds(tree)).toEqual(['1000']);
    expect(expandedIdsForSelection(tree, ['1201'])).toEqual(
      expect.arrayContaining(['1000', '1200']),
    );
    expect(selectionBreakdown(tree, ['1000', '1200', '1201', '1810'])).toEqual({
      menu: 2,
      button: 1,
      api: 1,
      total: 4,
    });
  });

  it('groups children by type and keeps platform scope out', () => {
    const resources: Resource[] = [
      {
        id: '2000',
        parentId: '0',
        resourceType: 'MENU',
        scope: 'T',
        resourceCode: 'demo:menu',
        resourceName: '演示菜单',
        status: 'ACTIVE',
        children: [
          {
            id: '2002',
            parentId: '2000',
            resourceType: 'API',
            scope: 'T',
            resourceCode: 'demo:api',
            resourceName: '演示接口',
            sortNo: 1,
            status: 'ACTIVE',
          },
          {
            id: '2001',
            parentId: '2000',
            resourceType: 'BUTTON',
            scope: 'T',
            resourceCode: 'demo:btn',
            resourceName: '演示按钮',
            sortNo: 2,
            status: 'ACTIVE',
          },
        ],
      },
    ];
    const tree = filterPackageTree(resources);
    expect(tree[0].children?.map((child) => child.resourceType)).toEqual(['BUTTON', 'API']);
  });

  it('maps backend resource snapshots to all selectable types and previews ancestors', () => {
    const resources = fixture();
    const tree = filterPackageTree(resources);

    expect(selectableIdsFromResources(tree, ['1200', '1201', '1810'])).toEqual([
      '1200',
      '1201',
      '1810',
    ]);
    expect(selectableIdsFromResources(tree, ['1200', '1201', '1100'])).toEqual(['1200', '1201']);

    const preview = buildPackagePreviewTree(resources, ['1201']);
    expect(preview).toEqual([
      {
        id: '1000',
        label: '系统管理',
        resourceType: 'DIR',
        children: [
          {
            id: '1200',
            label: '用户管理',
            resourceType: 'MENU',
            children: [
              {
                id: '1201',
                label: '新建用户',
                resourceType: 'BUTTON',
                children: undefined,
              },
            ],
          },
        ],
      },
    ]);
    const fullPreview = buildPackagePreviewTree(resources, ['1200', '1201', '1810', '1300']);
    expect(collectPreviewDefaultExpandedIds(fullPreview)).toEqual(['1000']);
    expect(collectPreviewExpandableIds(fullPreview)).toEqual(['1000', '1200']);
    expect(buildPackagePreviewTree(resources, ['1100'])).toEqual([]);
  });
});
