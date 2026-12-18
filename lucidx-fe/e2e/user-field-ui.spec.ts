import { expect, test, type Page } from '@playwright/test';
import type { User, UserCreateInput, UserUpdateInput, FieldAccess } from '../src/types/system';

// 全部 BFF 交互为隔离接口夹具，不使用账号凭据或共享业务库。
async function fixture(
  page: Page,
  mode: FieldAccess['read'],
  writable = false,
  rejectWrite = false,
) {
  const email = mode === 'RAW' ? 'private@example.org' : mode === 'MASKED' ? 'p***@***' : undefined;
  let user: User = {
    id: '51',
    username: 'field-user',
    nickname: '原昵称',
    status: 'ACTIVE',
    email,
    mobile: mode === 'HIDDEN' ? undefined : '138****1234',
    fieldAccess: {
      email: { read: mode, writable },
      mobile: { read: mode === 'HIDDEN' ? 'HIDDEN' : 'MASKED', writable: false },
    },
  };
  const writes: (UserCreateInput | UserUpdateInput)[] = [];
  const unexpected: string[] = [];
  const errors: string[] = [];
  page.on('pageerror', (error) => errors.push(error.message));
  await page.route('**/bff/**', async (route) => {
    const request = route.request();
    const path = new URL(request.url()).pathname;
    const respond = (data: unknown, code = 0, msg = '成功') =>
      route.fulfill({ status: code === 403 ? 403 : 200, json: { code, msg, data } });
    if (path === '/bff/auth/session')
      return respond({
        profile: {
          userId: '91',
          username: 'fixture',
          tenantId: '1',
          tenantCode: 'fixture',
          isolation: 'ROW',
          roles: [],
          sessionVersion: 0,
          permissions: [
            'system:user:list',
            'system:user:create',
            'system:user:update',
            'system:user:export',
          ],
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
              id: '1200',
              parentId: '1000',
              resourceType: 'MENU',
              resourceCode: 'system:user:list',
              resourceName: '用户管理',
              routePath: '/system/user',
              component: 'system/user/index',
              visible: true,
              perms: 'system:user:list',
            },
          ],
        },
      ]);
    if (path === '/bff/api/system/user/page')
      return respond({ records: [user], total: '1', pageNum: 1, pageSize: 10 });
    if (path === '/bff/api/system/user/51') return respond(user);
    if (path === '/bff/api/system/user/field-policy') return respond(user.fieldAccess);
    if (path === '/bff/api/system/user/export') {
      const csv =
        mode === 'HIDDEN'
          ? '\uFEFF"用户主键","用户名"\r\n"51","field-user"\r\n'
          : '\uFEFF"邮箱","手机号"\r\n"p***@***","138****1234"\r\n';
      return route.fulfill({ status: 200, contentType: 'text/csv;charset=UTF-8', body: csv });
    }
    if (path === '/bff/api/system/user' && ['POST', 'PUT'].includes(request.method())) {
      const input = request.postDataJSON() as UserCreateInput | UserUpdateInput;
      writes.push(input);
      if (rejectWrite) return respond(null, 403, '无权修改受保护字段，请申请字段修改权限');
      user = { ...user, ...input };
      return respond(request.method() === 'POST' ? '51' : null);
    }
    unexpected.push(`${request.method()} ${path}`);
    return respond(null, 1001, '未定义接口夹具');
  });
  await page.goto('/system/user');
  await page.waitForLoadState('networkidle');
  await expect(page.getByRole('heading', { name: '用户管理', exact: true })).toBeVisible();
  return { writes, unexpected, errors };
}

test('默认隐藏的字段没有原文或编辑输入，基本资料提交不带敏感字段', async ({ page }) => {
  const state = await fixture(page, 'HIDDEN');
  await expect(page.getByText('private@example.org', { exact: true })).toHaveCount(0);
  await expect(page.getByText('无查看权限', { exact: true })).toHaveCount(2);
  await page.getByRole('button', { name: '编辑', exact: true }).click();
  const dialog = page.getByRole('dialog');
  await expect(dialog.getByLabel('邮箱', { exact: true })).toHaveCount(0);
  await expect(dialog.getByLabel('手机号', { exact: true })).toHaveCount(0);
  await dialog.getByLabel('昵称', { exact: true }).fill('新昵称');
  await dialog.getByRole('button', { name: '保存', exact: true }).click();
  await expect(dialog).not.toBeVisible();
  expect(state.writes[0]).toEqual({ id: '51', nickname: '新昵称', status: 'ACTIVE' });
  expect(state.unexpected).toEqual([]);
  expect(state.errors).toEqual([]);
});

test('脱敏只读值不会被当作原文回传', async ({ page }) => {
  const state = await fixture(page, 'MASKED');
  await expect(page.getByText('p***@***', { exact: true })).toBeVisible();
  await page.getByRole('button', { name: '编辑', exact: true }).click();
  const dialog = page.getByRole('dialog');
  await expect(dialog.getByLabel('邮箱', { exact: true })).toBeDisabled();
  await expect(dialog.getByLabel('邮箱', { exact: true })).toHaveValue('p***@***');
  await dialog.getByLabel('昵称', { exact: true }).fill('只改昵称');
  await dialog.getByRole('button', { name: '保存', exact: true }).click();
  await expect(dialog).not.toBeVisible();
  expect(state.writes[0]).not.toHaveProperty('email');
  expect(state.writes[0]).not.toHaveProperty('mobile');
  expect(state.unexpected).toEqual([]);
  expect(state.errors).toEqual([]);
});

test('原文查看与写入独立，仅允许字段的变更被提交', async ({ page }) => {
  const state = await fixture(page, 'RAW', true);
  await page.getByRole('button', { name: '编辑', exact: true }).click();
  const dialog = page.getByRole('dialog');
  await expect(dialog.getByLabel('邮箱', { exact: true })).toHaveValue('private@example.org');
  await expect(dialog.getByLabel('手机号', { exact: true })).toBeDisabled();
  await dialog.getByLabel('邮箱', { exact: true }).fill('changed@example.org');
  await dialog.getByRole('button', { name: '保存', exact: true }).click();
  await expect(dialog).not.toBeVisible();
  expect(state.writes[0]).toMatchObject({ email: 'changed@example.org' });
  expect(state.writes[0]).not.toHaveProperty('mobile');
  expect(state.unexpected).toEqual([]);
  expect(state.errors).toEqual([]);
});

test('服务端撤销字段修改权限后，错误可见且表单不伪报成功', async ({ page }) => {
  const state = await fixture(page, 'RAW', true, true);
  await page.getByRole('button', { name: '编辑', exact: true }).click();
  const dialog = page.getByRole('dialog');
  await dialog.getByLabel('邮箱', { exact: true }).fill('changed@example.org');
  await dialog.getByRole('button', { name: '保存', exact: true }).click();
  await expect(dialog.getByRole('alert')).toContainText('无权修改受保护字段');
  await expect(dialog).toBeVisible();
  expect(state.writes).toHaveLength(1);
  expect(state.unexpected).toEqual([]);
  expect(state.errors).toEqual([]);
});

test('CSV 下载与脱敏显示一致，390px 深色界面无溢出', async ({ page }, testInfo) => {
  const state = await fixture(page, 'MASKED');
  const response = page.waitForResponse(
    (result) => new URL(result.url()).pathname === '/bff/api/system/user/export',
  );
  const downloaded = page.waitForEvent('download');
  await page.getByRole('button', { name: '导出用户', exact: true }).click();
  expect(await (await response).text()).toContain('p***@***');
  expect(await (await response).text()).not.toContain('private@example.org');
  expect((await downloaded).suggestedFilename()).toBe('users.csv');
  await page.setViewportSize({ width: 390, height: 844 });
  await page.evaluate(() => document.documentElement.setAttribute('data-theme', 'dark'));
  await page.getByRole('button', { name: '编辑', exact: true }).click();
  await expect(
    page.getByRole('dialog').getByRole('button', { name: '保存', exact: true }),
  ).toBeVisible();
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(
    true,
  );
  await page.screenshot({ path: testInfo.outputPath('user-fields-mobile.png'), fullPage: true });
  expect(state.unexpected).toEqual([]);
  expect(state.errors).toEqual([]);
});

test('新建默认隐藏，空的敏感字段不提交', async ({ page }) => {
  const state = await fixture(page, 'HIDDEN');
  await page.getByRole('button', { name: '新建用户', exact: true }).click();
  const dialog = page.getByRole('dialog');
  await dialog.getByLabel('用户名', { exact: true }).fill('field-new');
  await dialog.getByLabel('密码', { exact: true }).fill('OnlyTest_38!');
  await expect(dialog.getByLabel('邮箱', { exact: true })).toHaveCount(0);
  await dialog.getByRole('button', { name: '保存', exact: true }).click();
  await expect(dialog).not.toBeVisible();
  expect(state.writes[0]).not.toHaveProperty('email');
  expect(state.writes[0]).not.toHaveProperty('mobile');
  expect(state.unexpected).toEqual([]);
  expect(state.errors).toEqual([]);
});
