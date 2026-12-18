import { expect, type Page, test } from '@playwright/test';

// 独立 UI 验收：所有 BFF 请求使用显式测试夹具，不连接开发业务库。
async function fixture(page: Page, writable = true) {
  let organization = {
    id: '10',
    organizationCode: 'HQ',
    organizationName: '测试总部',
    sortNo: 0,
    status: 'ACTIVE',
  };
  const department = {
    id: '1',
    organizationId: '10',
    parentId: '0',
    departmentCode: 'RD',
    departmentName: '研发部门',
    sortNo: 0,
    status: 'ACTIVE',
    children: [
      {
        id: '2',
        organizationId: '10',
        parentId: '1',
        departmentCode: 'QA',
        departmentName: '质量部门',
        sortNo: 0,
        status: 'ACTIVE',
        children: [],
      },
    ],
  };
  let post = {
    id: '20',
    organizationId: '10',
    postCode: 'ENG',
    postName: '测试工程师',
    sortNo: 0,
    status: 'ACTIVE',
  };
  let membership = {
    primaryDepartmentId: null as string | null,
    departmentIds: [] as string[],
    postIds: [] as string[],
  };
  const writes: { method: string; path: string; body: unknown }[] = [];
  const unexpected: string[] = [];
  const errors: string[] = [];
  page.on('pageerror', (error) => errors.push(error.message));
  const kinds = ['organization', 'department', 'post', 'user'];
  const permissions = kinds.flatMap((kind) =>
    (writable ? ['list', 'create', 'update', 'delete', 'assign-membership'] : ['list']).map(
      (action) => `system:${kind}:${action}`,
    ),
  );
  const names = {
    organization: '组织管理',
    department: '部门管理',
    post: '岗位管理',
    user: '用户管理',
  };
  await page.route('**/bff/**', async (route) => {
    const request = route.request();
    const path = new URL(request.url()).pathname;
    const method = request.method();
    const respond = (data: unknown, code = 0, msg = '成功') =>
      route.fulfill({ status: 200, json: { code, msg, data } });
    if (path === '/bff/auth/session')
      return respond({
        profile: {
          userId: '31',
          username: 'fixture-user',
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
          children: kinds.map((kind, index) => ({
            id: String(100 + index),
            parentId: '1000',
            resourceType: 'MENU',
            resourceCode: `system:${kind}:list`,
            resourceName: names[kind as keyof typeof names],
            routePath: `/system/${kind}`,
            component: `system/${kind}/index`,
            visible: true,
            perms: `system:${kind}:list`,
            sortNo: index,
          })),
        },
      ]);
    if (method !== 'GET')
      writes.push({ method, path, body: method === 'DELETE' ? null : request.postDataJSON() });
    if (path === '/bff/api/system/organization/page')
      return respond({ records: [organization], total: '1', pageNum: 1, pageSize: 10 });
    if (path === '/bff/api/system/organization' && method === 'POST') {
      organization = { ...organization, ...request.postDataJSON() };
      return respond('10');
    }
    if (path === '/bff/api/system/organization/10' && method === 'DELETE')
      return respond(null, 1004, '存在引用：研发部门（1）');
    if (path.endsWith('/organizations')) return respond([organization]);
    if (path === '/bff/api/system/department/tree') return respond([department]);
    if (path === '/bff/api/system/post/page')
      return respond({ records: [post], total: '1', pageNum: 1, pageSize: 10 });
    if (path === '/bff/api/system/post' && (method === 'POST' || method === 'PUT')) {
      post = { ...post, ...request.postDataJSON() };
      return respond(method === 'POST' ? '20' : null);
    }
    if (path === '/bff/api/system/user/page')
      return respond({
        records: [
          {
            id: '31',
            username: '测试成员',
            status: 'ACTIVE',
            primaryDepartmentName: membership.primaryDepartmentId ? '研发部门' : null,
            postNames: membership.postIds.length ? ['测试工程师'] : [],
          },
        ],
        total: '1',
        pageNum: 1,
        pageSize: 10,
      });
    if (path === '/bff/api/system/user/membership-options')
      return respond({
        organizations: [organization],
        departments: [{ ...department, children: [] }, department.children[0]],
        posts: [post],
      });
    if (path === '/bff/api/system/user/31/membership') {
      if (method === 'PUT') {
        membership = request.postDataJSON();
        return respond(null);
      }
      return respond(membership);
    }
    unexpected.push(`${method} ${path}`);
    await route.abort();
  });
  return { writes, unexpected, errors };
}

function assertClean(result: Awaited<ReturnType<typeof fixture>>) {
  expect(result.unexpected).toEqual([]);
  expect(result.errors).toEqual([]);
}

test('组织新建、引用拒删、部门树与用户归属的浏览器闭环', async ({ page }) => {
  const result = await fixture(page);
  await page.goto('/system/organization');
  await expect(page.getByRole('heading', { name: '组织管理', exact: true })).toBeVisible();
  await page.getByRole('button', { name: '新建组织', exact: true }).click();
  const dialog = page.getByRole('dialog');
  await dialog.getByLabel('组织编码', { exact: true }).fill('NEW');
  await dialog.getByLabel('组织名称', { exact: true }).fill('浏览器测试总部');
  await dialog.getByRole('button', { name: '保存', exact: true }).click();
  await expect(page.locator('tbody')).toContainText('浏览器测试总部');
  await page.getByRole('button', { name: '删除', exact: true }).click();
  await page.getByRole('button', { name: '确认删除', exact: true }).click();
  await expect(dialog.getByRole('alert')).toContainText('存在引用：研发部门');
  await dialog.getByRole('button', { name: '取消', exact: true }).click();
  await page.getByRole('link', { name: '部门管理', exact: true }).click();
  await expect(page.locator('tbody')).toContainText('质量部门');
  await page.getByRole('button', { name: '收起全部', exact: true }).click();
  await expect(page.locator('tbody')).not.toContainText('质量部门');
  await page.getByLabel('部门关键字', { exact: true }).fill('质量');
  await page.getByRole('button', { name: '查询', exact: true }).click();
  await expect(page.locator('tbody')).toContainText('研发部门');
  await expect(page.locator('tbody')).toContainText('质量部门');
  await page.getByRole('link', { name: '用户管理', exact: true }).click();
  await page.getByRole('button', { name: '组织归属', exact: true }).click();
  await dialog.getByRole('checkbox', { name: '研发部门', exact: true }).check();
  await dialog.getByRole('checkbox', { name: /测试工程师/ }).check();
  await dialog.getByRole('button', { name: '保存归属', exact: true }).click();
  await expect(dialog).not.toBeVisible();
  await expect(page.locator('tbody')).toContainText('研发部门');
  expect(result.writes.find((value) => value.path.endsWith('/membership'))?.body).toEqual({
    primaryDepartmentId: '1',
    departmentIds: ['1'],
    postIds: ['20'],
  });
  assertClean(result);
});

test('岗位新建和编辑保留编码与组织身份', async ({ page }) => {
  const result = await fixture(page);
  await page.goto('/system/post');
  await expect(page.locator('tbody')).toContainText('测试工程师');
  await page.getByRole('button', { name: '新建岗位', exact: true }).click();
  const dialog = page.getByRole('dialog');
  await dialog.getByLabel('岗位编码', { exact: true }).fill('OPS');
  await dialog.getByLabel('岗位名称', { exact: true }).fill('运维岗位');
  await dialog.getByRole('button', { name: '保存', exact: true }).click();
  await expect(page.locator('tbody')).toContainText('运维岗位');
  await page.getByRole('button', { name: '编辑', exact: true }).click();
  await expect(dialog.getByLabel('岗位编码', { exact: true })).toBeDisabled();
  await expect(dialog.getByRole('combobox', { name: '所属组织', exact: true })).toBeDisabled();
  await dialog.getByLabel('岗位名称', { exact: true }).fill('高级运维岗位');
  await dialog.getByRole('button', { name: '保存', exact: true }).click();
  await expect(page.locator('tbody')).toContainText('高级运维岗位');
  expect(result.writes.find((value) => value.method === 'POST')?.body).toEqual({
    organizationId: '10',
    postCode: 'OPS',
    postName: '运维岗位',
    sortNo: 0,
  });
  expect(result.writes.find((value) => value.method === 'PUT')?.body).toEqual({
    id: '20',
    postName: '高级运维岗位',
    sortNo: 0,
    status: 'ACTIVE',
  });
  assertClean(result);
});

test('浅色、深色与窄屏归属交互无页面溢出', async ({ page }) => {
  const result = await fixture(page);
  await page.setViewportSize({ width: 1440, height: 900 });
  await page.goto('/system/organization');
  await expect(page.locator('tbody')).toContainText('测试总部');
  await page.screenshot({ path: 'test-results/a1-organization-light.png', fullPage: true });
  await page.getByTestId('theme-toggle').click();
  await expect(page.locator('html')).toHaveAttribute('data-theme', 'dark');
  await page.screenshot({ path: 'test-results/a1-organization-dark.png', fullPage: true });
  await page.goto('/system/user');
  await page.getByRole('button', { name: '组织归属', exact: true }).click();
  await expect(page.getByRole('dialog')).toContainText('岗位不会自动授予权限角色');
  await page.setViewportSize({ width: 390, height: 844 });
  await expect(page.getByRole('button', { name: '保存归属', exact: true })).toBeVisible();
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(
    true,
  );
  await page.screenshot({ path: 'test-results/a1-membership-mobile.png', fullPage: true });
  assertClean(result);
});

test('只读权限不出现新建、删除及归属写入口', async ({ page }) => {
  const result = await fixture(page, false);
  await page.goto('/system/organization');
  await expect(page.locator('tbody')).toContainText('测试总部');
  await expect(page.getByRole('button', { name: '新建组织', exact: true })).toHaveCount(0);
  await expect(page.getByRole('button', { name: '删除', exact: true })).toHaveCount(0);
  await page.goto('/system/user');
  await expect(page.locator('tbody')).toContainText('测试成员');
  await expect(page.getByRole('button', { name: '组织归属', exact: true })).toHaveCount(0);
  expect(result.writes).toEqual([]);
  assertClean(result);
});
