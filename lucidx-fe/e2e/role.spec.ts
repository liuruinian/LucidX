import { expect, type Page, test } from '@playwright/test';
import { adminCredentials, login, logout, sidebar, submitLogin } from './helpers';

function enterprise() {
  const tenantCode = process.env.E2E_BUSINESS_TENANT_CODE;
  if (!tenantCode) throw new Error('缺少隔离企业测试租户');
  return { ...adminCredentials(), tenantCode };
}

async function enterRoles(page: Page) {
  await sidebar(page).getByRole('link', { name: '角色管理', exact: true }).click();
  await expect(page.getByRole('heading', { name: '角色管理', exact: true })).toBeVisible();
}

async function loginAgain(page: Page) {
  await expect(page).toHaveURL(/\/login\?.*reason=expired/);
  await submitLogin(page, enterprise());
  await expect(page).toHaveURL(/\/system\/role$/);
}

test('平台总览只读，按租户和状态过滤并查看已保存的授权', async ({ page }) => {
  await login(page, adminCredentials());
  await enterRoles(page);
  const admin = page.getByRole('row').filter({ hasText: 'ROLE_ADMIN' });
  await expect(admin).toContainText('平台租户');
  await expect(page.getByText(/全租户只读视图/)).toBeVisible();
  for (const name of ['新建角色', '编辑', '资源授权', '删除']) {
    await expect(page.getByRole('button', { name, exact: true })).toHaveCount(0);
  }
  const dialog = page.getByRole('dialog');
  await admin.getByRole('button', { name: '查看授权' }).click();
  await expect(dialog.getByRole('checkbox', { name: /^用户管理（/ })).toBeDisabled();
  await expect(dialog.getByRole('button', { name: '保存授权' })).toHaveCount(0);
  await dialog.getByRole('button', { name: '关闭', exact: true }).click();
  const search = page.getByLabel('角色关键字');
  await search.fill('  ' + enterprise().tenantCode + '  ');
  await search.press('Enter');
  await expect(admin).toHaveCount(0);
  const tenantAdmin = page.getByRole('row').filter({ hasText: 'TENANT_ADMIN' });
  await expect(tenantAdmin).toContainText(enterprise().tenantCode);
  await page.getByRole('combobox', { name: '角色状态' }).click();
  await page.getByRole('option', { name: '停用' }).click();
  await page.getByRole('button', { name: '查询', exact: true }).click();
  await expect(tenantAdmin).toHaveCount(0);
  await page.getByRole('button', { name: '重置', exact: true }).click();
  await expect(admin).toBeVisible();
  await page.setViewportSize({ width: 390, height: 844 });
  await admin.getByRole('button', { name: '查看详情' }).click();
  await expect(dialog).toContainText('平台管理员');
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(
    true,
  );
});

test('企业登录不发起平台统计请求，授权展示权限池，读取失败时禁止写入', async ({ page }) => {
  const tenantQueries: string[] = [];
  page.on('request', (req) => {
    if (new URL(req.url()).pathname === '/bff/api/system/tenant/page')
      tenantQueries.push(req.method());
  });
  await login(page, enterprise());
  await enterRoles(page);
  expect(tenantQueries).toEqual([]);
  await expect(sidebar(page).locator('.basic-layout__workspace-tag')).toHaveText('企业租户');
  const role = page.getByRole('row').filter({ hasText: 'TENANT_ADMIN' });
  await expect(role.getByRole('button', { name: '删除' })).toBeDisabled();
  await page.route('**/bff/api/system/role/*?view=resources', (route) => route.abort('failed'), {
    times: 1,
  });
  await role.getByRole('button', { name: '资源授权' }).click();
  const dialog = page.getByRole('dialog');
  const submit = dialog.getByRole('button', { name: '保存授权' });
  await expect(dialog.getByRole('alert')).toBeVisible();
  await expect(submit).toBeDisabled();
  await dialog.getByRole('button', { name: '重试', exact: true }).click();
  await expect(dialog.getByText('当前勾选与已保存授权一致。')).toBeVisible();
  await expect(dialog.getByRole('checkbox', { name: /^租户管理（/ })).toHaveCount(0);
  await expect(submit).toBeDisabled();
  await dialog.getByRole('button', { name: '收起全部' }).click();
  await dialog.getByRole('button', { name: '展开 系统管理' }).click();
  await dialog.getByRole('button', { name: '展开 用户管理' }).click();
  await dialog.getByRole('checkbox', { name: /^新建用户（/ }).uncheck();
  await expect(dialog.getByRole('checkbox', { name: /^用户管理（/ })).toBeChecked({
    indeterminate: true,
  });
  await expect(dialog.locator('.diff-summary')).toContainText('移除 1 项');
  await page.setViewportSize({ width: 390, height: 740 });
  await expect(dialog.getByLabel('确认移除授权')).toBeInViewport({ ratio: 1 });
  await expect(dialog.getByText(/仍有.*同一权限标识/)).toBeVisible();
  await expect(dialog.getByText('system:user:create', { exact: true }).last()).toBeVisible();
  await dialog.getByRole('button', { name: /一并移除同标识资源/ }).click();
  await expect(dialog.locator('.diff-summary')).toContainText('移除 2 项');
  await expect(dialog.getByRole('checkbox', { name: /^新建用户接口（/ })).not.toBeChecked();
  await expect(dialog.getByRole('checkbox', { name: /^编辑用户（/ })).toBeChecked();
  await expect(submit).toBeDisabled();
  await dialog.getByRole('button', { name: '取消' }).click();
});

test('关闭联动只授予一个菜单，实际用户重新登录验证授权与撤权', async ({ page }, info) => {
  test.setTimeout(120000);
  const actor = enterprise();
  const roleCode = 'E2E_EXACT_' + info.retry;
  const username = 'exactviewer' + info.retry;
  const user = { tenantCode: actor.tenantCode, username, password: crypto.randomUUID() };
  const dialog = page.getByRole('dialog');
  const role = page.getByRole('row').filter({ hasText: roleCode });
  const userLink = sidebar(page).getByRole('link', { name: '用户管理', exact: true });
  const menu = dialog.getByRole('checkbox', { name: '用户管理（system:user:list）' });
  const submit = dialog.getByRole('button', { name: '保存授权' });
  await login(page, actor);
  await enterRoles(page);
  await page.getByRole('button', { name: '新建角色' }).click();
  await dialog.getByLabel('角色编码').fill(' ' + roleCode + ' ');
  await dialog.getByLabel('角色名称').fill('精确授权回归');
  await dialog.getByRole('button', { name: '保存', exact: true }).click();
  await role.getByRole('button', { name: '资源授权' }).click();
  await dialog.getByRole('switch', { name: '节点联动' }).click();
  await menu.check();
  await expect(dialog.locator('.diff-summary')).toContainText(
    '新增 1 项，移除 0 项，保存后共 1 项',
  );
  await submit.click();
  await loginAgain(page);
  await role.getByRole('button', { name: '资源授权' }).click();
  await expect(dialog.locator('.assign-footer')).toContainText('已选 1 个资源');
  await expect(submit).toBeDisabled();
  await dialog.getByRole('switch', { name: '节点联动' }).click();
  await expect(menu).toBeChecked();
  await dialog.getByRole('button', { name: '取消' }).click();
  await userLink.click();
  await page.getByRole('button', { name: '新建用户' }).click();
  await dialog.getByLabel('用户名').fill(username);
  await dialog.locator('input[type="password"]').fill(user.password);
  await dialog.getByLabel('昵称').fill('验收查看员');
  await dialog.getByRole('button', { name: '保存', exact: true }).click();
  await expect(dialog).toBeHidden();
  const userRow = page.getByRole('row').filter({ hasText: username });
  await userRow.getByRole('button', { name: '角色', exact: true }).click();
  await dialog.getByRole('checkbox', { name: new RegExp(roleCode) }).check();
  await dialog.getByRole('button', { name: '保存', exact: true }).click();
  await expect(page).toHaveURL(/\/login\?.*reason=expired/);
  await submitLogin(page, user);
  await expect(userLink).toBeVisible();
  await userLink.click();
  await expect(page.getByRole('heading', { name: '用户管理' })).toBeVisible();
  await expect(page.getByRole('button', { name: '新建用户' })).toHaveCount(0);
  await logout(page);
  await login(page, actor);
  await enterRoles(page);
  await role.getByRole('button', { name: '资源授权' }).click();
  await dialog.getByRole('button', { name: '清空', exact: true }).click();
  await expect(dialog.locator('.diff-summary')).toContainText('移除 1 项，保存后共 0 项');
  await expect(submit).toBeDisabled();
  await dialog.getByLabel('确认移除授权').check();
  await submit.click();
  await loginAgain(page);
  await role.getByRole('button', { name: '资源授权' }).click();
  await expect(dialog.locator('.assign-footer')).toContainText('已选 0 个资源');
  await dialog.getByRole('button', { name: '取消' }).click();
  await logout(page);
  await login(page, user);
  await expect(userLink).toHaveCount(0);
  await expect(sidebar(page).getByRole('link', { name: '角色管理' })).toHaveCount(0);
  await logout(page);
  await login(page, actor);
  await enterRoles(page);
  await role.getByRole('button', { name: '删除', exact: true }).click();
  await expect(dialog).toContainText(roleCode);
  await dialog.getByRole('button', { name: '确认删除' }).click();
  await loginAgain(page);
  await expect(role).toHaveCount(0);
});
