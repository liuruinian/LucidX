import { expect, type Page, test } from '@playwright/test';
import type { Role, RoleCreateInput } from '../src/types/system';

// 独立浏览器接口夹具，不连接共享业务库，不使用真实账号或令牌。
async function fixture(page: Page, writable = true, failDirectory = false) {
  let role: Role = {
    id: '501',
    roleCode: 'ROLE_SCOPE',
    roleName: '范围测试角色',
    dataScope: 'CUSTOM',
    status: 'ACTIVE',
    protectedRole: false,
    scopeOrganizationIds: [],
    scopeDepartmentIds: ['11'],
  };
  const writes: RoleCreateInput[] = [];
  const unexpected: string[] = [];
  const errors: string[] = [];
  page.on('pageerror', (error) => errors.push(error.message));
  const permissions = [
    'system:role:list',
    ...(writable ? ['system:role:create', 'system:role:update'] : []),
  ];
  await page.route('**/bff/**', async (route) => {
    const request = route.request();
    const path = new URL(request.url()).pathname;
    const respond = (data: unknown, code = 0, msg = '成功') =>
      route.fulfill({ status: 200, json: { code, msg, data } });
    if (path === '/bff/auth/session')
      return respond({
        profile: {
          userId: '91',
          username: 'fixture',
          tenantId: '1',
          tenantCode: 'fixture',
          isolation: 'ROW',
          permissions,
          roles: [],
          sessionVersion: 0,
        },
        csrfToken: 'fixture-csrf',
        expiresIn: 3600,
      });
    if (path === '/bff/api/system/menu/nav')
      return respond([
        {
          id: '1000',
          resourceType: 'DIR',
          resourceCode: 'system',
          resourceName: '系统管理',
          visible: true,
          children: [
            {
              id: '1300',
              parentId: '1000',
              resourceType: 'MENU',
              resourceCode: 'system:role:list',
              resourceName: '角色管理',
              routePath: '/system/role',
              component: 'system/role/index',
              visible: true,
              perms: 'system:role:list',
            },
          ],
        },
      ]);
    if (path === '/bff/api/system/role/page')
      return respond({ records: [role], total: '1', pageNum: 1, pageSize: 10 });
    if (path === '/bff/api/system/role/501') return respond(role);
    if (path === '/bff/api/system/role/scope-options') {
      if (failDirectory) {
        failDirectory = false;
        return respond(null, 1001, '范围目录加载失败，请重试');
      }
      return respond({
        organizations: [
          {
            id: '10',
            organizationCode: 'HQ',
            organizationName: '测试总部',
            sortNo: 0,
            status: 'ACTIVE',
          },
        ],
        departments: [
          {
            id: '11',
            organizationId: '10',
            parentId: '0',
            departmentCode: 'RD',
            departmentName: '研发部门',
            sortNo: 0,
            status: 'ACTIVE',
            children: [],
          },
          {
            id: '12',
            organizationId: '10',
            parentId: '11',
            departmentCode: 'QA',
            departmentName: '质量部门',
            sortNo: 0,
            status: 'ACTIVE',
            children: [],
          },
        ],
        posts: [],
      });
    }
    if (path === '/bff/api/system/role' && ['POST', 'PUT'].includes(request.method())) {
      const input = request.postDataJSON() as RoleCreateInput;
      writes.push(input);
      role = { ...role, ...input };
      return respond(request.method() === 'POST' ? '501' : null);
    }
    unexpected.push(`${request.method()} ${path}`);
    return respond(null, 1001, '未定义接口夹具');
  });
  await page.goto('/system/role');
  await page.waitForLoadState('networkidle');
  await expect(page.getByRole('heading', { name: '角色管理', exact: true })).toBeVisible();
  return { writes, unexpected, errors };
}

async function scope(page: Page, name: string) {
  await page.getByRole('combobox', { name: '数据范围', exact: true }).click();
  await page.getByRole('option', { name, exact: true }).click();
}

test('CUSTOM 编辑回显显式部门，切换 DEPT_TREE 清除自定义集合', async ({ page }) => {
  const state = await fixture(page);
  await page.getByRole('button', { name: '编辑', exact: true }).click();
  const dialog = page.getByRole('dialog');
  await expect(dialog.getByRole('checkbox', { name: '研发部门', exact: true })).toBeChecked();
  await expect(dialog.getByRole('checkbox', { name: '质量部门', exact: true })).not.toBeChecked();
  await scope(page, '主部门及子部门');
  await dialog.getByRole('button', { name: '保存', exact: true }).click();
  await expect(dialog).not.toBeVisible();
  expect(state.writes).toHaveLength(1);
  expect(state.writes[0]).toMatchObject({
    dataScope: 'DEPT_TREE',
    scopeOrganizationIds: [],
    scopeDepartmentIds: [],
  });
  await expect(page.getByText('主部门及子部门', { exact: true })).toBeVisible();
  expect(state.unexpected).toEqual([]);
  expect(state.errors).toEqual([]);
});

test('新建 CUSTOM 的组织和部门独立选择，不联动子节点', async ({ page }) => {
  const state = await fixture(page);
  await page.getByRole('button', { name: '新建角色', exact: true }).click();
  await page.getByLabel('角色编码', { exact: true }).fill('ROLE_REVIEW');
  await page.getByLabel('角色名称', { exact: true }).fill('审阅范围');
  await scope(page, '指定组织与部门');
  const dialog = page.getByRole('dialog');
  await dialog.getByRole('checkbox', { name: '研发部门', exact: true }).check();
  await expect(dialog.getByRole('checkbox', { name: '质量部门', exact: true })).not.toBeChecked();
  await dialog
    .locator('fieldset')
    .filter({ has: page.getByText('指定组织', { exact: true }) })
    .getByRole('checkbox', { name: '测试总部', exact: true })
    .check();
  await dialog.getByRole('button', { name: '保存', exact: true }).click();
  await expect(dialog).not.toBeVisible();
  expect(state.writes[0]).toMatchObject({
    roleCode: 'ROLE_REVIEW',
    dataScope: 'CUSTOM',
    scopeDepartmentIds: ['11'],
    scopeOrganizationIds: ['10'],
  });
  expect(state.unexpected).toEqual([]);
  expect(state.errors).toEqual([]);
});

test('目录失败禁止保存，重试后在深色 390px 下可操作', async ({ page }, testInfo) => {
  const state = await fixture(page, true, true);
  await page.setViewportSize({ width: 390, height: 844 });
  await page.evaluate(() => document.documentElement.setAttribute('data-theme', 'dark'));
  await page.getByRole('button', { name: '编辑', exact: true }).click();
  const dialog = page.getByRole('dialog');
  await expect(dialog.getByRole('alert').filter({ hasText: '范围目录加载失败' })).toBeVisible();
  await expect(dialog.getByRole('button', { name: '保存', exact: true })).toBeDisabled();
  await dialog.getByRole('button', { name: '重试', exact: true }).click();
  await expect(dialog.getByRole('checkbox', { name: '研发部门', exact: true })).toBeChecked();
  await expect(dialog.getByRole('button', { name: '保存', exact: true })).toBeEnabled();
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(
    true,
  );
  await page.screenshot({ path: testInfo.outputPath('role-custom-mobile.png'), fullPage: true });
  await dialog.getByRole('button', { name: '保存', exact: true }).click();
  await expect(dialog).not.toBeVisible();
  expect(state.unexpected).toEqual([]);
  expect(state.errors).toEqual([]);
});

test('只有查看权限不显示新增和编辑', async ({ page }) => {
  const state = await fixture(page, false);
  await expect(page.getByText('指定组织与部门', { exact: true })).toBeVisible();
  await expect(page.getByRole('button', { name: '新建角色', exact: true })).toHaveCount(0);
  await expect(page.getByRole('button', { name: '编辑', exact: true })).toHaveCount(0);
  expect(state.writes).toEqual([]);
  expect(state.unexpected).toEqual([]);
  expect(state.errors).toEqual([]);
});
