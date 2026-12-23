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
  narrowPackageTree,
  packageStats,
  availablePackageIds,
  applySelectionToMatches,
  validateImpact,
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
  it('检索目录会保留路径，但批量修改只操作命中项，保留隐藏选择', () => {
    const tree = filterPackageTree(fixture());
    const found = narrowPackageTree(tree, ' 新建用户 ', '', undefined);
    expect(collectPackageNodeIds(found.nodes)).toEqual(['1000', '1200', '1201']);
    expect([...found.matches]).toEqual(['1201']);
    const selected = applySelectionToMatches(tree, ['1300'], found.matches, 'all');
    expect(selected).toEqual(['1201', '1300']);
    expect(applySelectionToMatches(tree, selected, found.matches, 'invert')).toEqual(['1300']);
    expect(applySelectionToMatches(tree, selected, found.matches, 'clear')).toEqual(['1300']);
    expect(narrowPackageTree(tree, '', 'API', new Set(selected)).nodes).toHaveLength(0);
    expect(availablePackageIds(tree).size).toBe(5);
    expect(packageStats(tree, new Set(selected)).get('1200')).toMatchObject({
      selected: 1,
      total: 3,
    });
  });
  it('接口路径、权限标识和只看已选可以组合检索', () => {
    const tree = filterPackageTree(fixture());
    const api = tree[0].children![0].children![1];
    api.apiPattern = '/system/member/page';
    api.perms = 'member:observe';
    expect([...narrowPackageTree(tree, '/MEMBER', 'API', new Set(['1810'])).matches]).toEqual([
      '1810',
    ]);
    expect([...narrowPackageTree(tree, 'observe', '').matches]).toEqual(['1810']);
    expect(narrowPackageTree(tree, 'observe', 'BUTTON').matches.size).toBe(0);
  });
  it('拒绝和编辑目标、精确增减集合或角色计数不符的影响预览', () => {
    const actual = {
      packageId: '1',
      addedResources: ['3'],
      removedResources: ['4'],
      addedCount: 1,
      removedCount: 1,
      totalResourceCount: 2,
      affectedTenants: '1',
      roleGrantsToRevoke: '2',
      rolesAffected: '1',
      sessionInvalidatedTenants: '1',
      changed: true,
      impactRevision: 'impact',
    };
    const check = (value: typeof actual) => validateImpact(value, '1', ['2', '4'], ['2', '3']);
    expect(check(actual)).toBe(true);
    for (const data of [
      { ...actual, packageId: '2' },
      { ...actual, removedResources: ['2'] },
      { ...actual, addedCount: 2 },
      { ...actual, rolesAffected: '3' },
      { ...actual, impactRevision: '' },
      { ...actual, changed: false },
    ]) {
      expect(check(data)).toBe(false);
    }
  });
  it('联动仅修改目标分支，编辑另一菜单不能清除精确分配的上级', () => {
    const tree = filterPackageTree(fixture());
    expect(togglePackageSelection(tree, ['1200'], '1300', true)).toEqual(['1200', '1300']);
    expect(togglePackageSelection(tree, ['1200'], '1200', true)).toEqual(['1200', '1201', '1810']);
    expect(togglePackageSelection(tree, ['1201'], '1810', true)).toEqual(['1201', '1810']);
  });
  it('全选和联动不会新增停用资源，允许保留并单独移除旧绑定', () => {
    const tree = filterPackageTree(fixture());
    tree[0].children![0].children![0].status = 'DISABLED';
    expect(togglePackageSelection(tree, [], '1200', true)).toEqual(['1200', '1810']);
    expect(togglePackageSelection(tree, [], '1201', false)).toEqual([]);
    expect(togglePackageSelection(tree, ['1201'], '1300', true)).toEqual(['1201', '1300']);
    expect(togglePackageSelection(tree, ['1201'], '1201', false)).toEqual([]);
  });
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

    // 取消单个按钮仍保留菜单与目录自身的授权。
    selected = togglePackageSelection(tree, selected, '1201', true);
    expect(selected).toEqual(['1000', '1200', '1810', '1300']);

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
