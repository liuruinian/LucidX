import { describe, expect, it } from 'vitest';
import {
  departmentActive,
  departmentIds,
  flattenDepartments,
  membershipTree,
  parentOptions,
} from './organizationTree';
import type { Department, OrganizationDirectory } from '@/types/organization';

function node(
  id: string,
  parentId: string,
  name: string,
  children: Department[] = [],
  status = 'ACTIVE',
): Department {
  return {
    id,
    parentId,
    departmentName: name,
    departmentCode: `DP${id}`,
    organizationId: '10',
    sortNo: 0,
    status,
    children,
  };
}

function tree() {
  return [node('1', '0', '研发', [node('2', '1', '产品', [node('3', '2', '平台')])])];
}

function directory(): OrganizationDirectory {
  return {
    organizations: [
      { id: '10', organizationCode: 'HQ', organizationName: '总部', status: 'ACTIVE', sortNo: 0 },
    ],
    departments: [node('1', '0', '研发'), node('2', '1', '产品'), node('3', '2', '平台')],
    posts: [],
  };
}

describe('organization tree contracts', () => {
  it('keeps expansion state and collects stable string ids', () => {
    expect(departmentIds(tree())).toEqual(['1', '2', '3']);
    expect(flattenDepartments(tree(), new Set()).map((value) => value.id)).toEqual(['1']);
    expect(flattenDepartments(tree(), new Set(['1'])).map((value) => value.id)).toEqual(['1', '2']);
    expect(flattenDepartments(tree(), new Set(['1', '2'])).map((value) => value.depth)).toEqual([
      0, 1, 2,
    ]);
  });
  it('preserves ancestor context while filtering names and status', () => {
    expect(flattenDepartments(tree(), new Set(), '平台').map((value) => value.id)).toEqual([
      '1',
      '2',
      '3',
    ]);
    const nodes = [node('1', '0', '研发', [node('2', '1', '停用部门', [], 'DISABLED')])];
    expect(flattenDepartments(nodes, new Set(), '', 'DISABLED').map((value) => value.id)).toEqual([
      '1',
      '2',
    ]);
    expect(flattenDepartments(tree(), new Set(), 'missing')).toEqual([]);
  });
  it('does not offer the edited node or its descendants as parents', () => {
    expect(parentOptions(tree(), '2').map((value) => value.value)).toEqual(['0', '1']);
  });
  it('rejects inactive organizations, ancestors, or invalid chains', () => {
    const options = directory();
    expect(departmentActive('3', options)).toBe(true);
    options.departments[0]!.status = 'DISABLED';
    expect(departmentActive('3', options)).toBe(false);
    options.departments[0]!.status = 'ACTIVE';
    options.organizations[0]!.status = 'DISABLED';
    expect(departmentActive('3', options)).toBe(false);
    expect(departmentActive('unknown', options)).toBe(false);
    options.organizations[0]!.status = 'ACTIVE';
    options.departments[0]!.parentId = '3';
    expect(departmentActive('3', options)).toBe(false);
  });
  it('allows removing an existing inactive binding but not adding it', () => {
    const options = directory();
    options.departments[0]!.status = 'DISABLED';
    expect(membershipTree(options, [])[0]?.children?.[0]?.disabled).toBe(true);
    expect(membershipTree(options, ['1'])[0]?.children?.[0]?.disabled).toBe(false);
    expect(membershipTree(options, ['1'])[0]?.disabled).toBe(true);
  });

  it('flattens a 100-level department tree without losing depth or ancestor context', () => {
    let current: Department[] = [];
    for (let index = 100; index >= 1; index -= 1) {
      current = [
        node(String(index), index === 1 ? '0' : String(index - 1), `部门${index}`, current),
      ];
    }
    const rows = flattenDepartments(current, new Set(), '部门100');
    expect(rows).toHaveLength(100);
    expect(rows.at(-1)?.depth).toBe(99);
    expect(rows[0]?.id).toBe('1');
    expect(rows.at(-1)?.id).toBe('100');
  });
});
