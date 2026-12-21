import { expect, test } from '@playwright/test';
import { adminCredentials, login, logout, sidebar, submitLogin } from './helpers';

test('建租户、建角色、分配资源、建用户并切换登录验证可见性', async ({ page }) => {
  const uncaught: string[] = [];
  page.on('pageerror', (error) => uncaught.push(error.message));
  const suffix = `${Date.now()}`.slice(-8);
  const tenantCode = `e2e${suffix}`;
  const roleCode = `E2E${suffix}`;
  const username = `e2euser${suffix}`;
  const userPassword = `Aa9!${crypto.randomUUID()}`;
  const admin = adminCredentials();

  await login(page, admin);

  await sidebar(page).getByRole('link', { name: '租户管理' }).click();
  await page.getByRole('button', { name: '新建租户' }).click();
  let dialog = page.getByRole('dialog');
  await dialog.getByLabel('租户编码').fill(tenantCode);
  await dialog.getByLabel('租户名称').fill(`E2E租户${suffix}`);
  await dialog.getByRole('button', { name: '保存', exact: true }).click();
  await expect(dialog).toBeHidden();
  await page.getByLabel('租户关键字').fill(tenantCode);
  await page.getByRole('button', { name: '查询', exact: true }).click();
  await expect(page.getByText(tenantCode, { exact: true })).toBeVisible();

  // 平台全租户视图仅能读业务数据，企业角色和用户必须由企业身份维护。
  const businessTenant = process.env.E2E_BUSINESS_TENANT_CODE;
  if (!businessTenant) {
    throw new Error('缺少企业测试租户 E2E_BUSINESS_TENANT_CODE');
  }
  await logout(page);
  const operator = {
    tenantCode: businessTenant,
    username: process.env.E2E_BUSINESS_USERNAME ?? admin.username,
    password: process.env.E2E_BUSINESS_PASSWORD ?? admin.password,
  };
  await login(page, operator);
  await expect(sidebar(page).getByRole('link', { name: '租户管理' })).toHaveCount(0);
  await sidebar(page).getByRole('link', { name: '角色管理' }).click();
  await page.getByRole('button', { name: '新建角色' }).click();
  dialog = page.getByRole('dialog');
  await dialog.getByLabel('角色编码').fill(roleCode);
  await dialog.getByLabel('角色名称').fill(`E2E角色${suffix}`);
  await dialog.getByRole('button', { name: '保存', exact: true }).click();
  await expect(dialog).toBeHidden();
  await page.getByLabel('角色关键字').fill(roleCode);
  await page.getByRole('button', { name: '查询', exact: true }).click();

  const roleRow = page.getByRole('row').filter({ hasText: roleCode });
  await roleRow.getByRole('button', { name: '资源授权' }).click();
  dialog = page.getByRole('dialog');
  await expect(dialog.getByText('用户管理', { exact: true })).toBeVisible();
  await expect(dialog.getByText('新建用户', { exact: true })).toHaveCount(0);
  await dialog.getByRole('button', { name: '展开全部', exact: true }).click();
  await expect(dialog.getByText('新建用户', { exact: true })).toBeVisible();
  await dialog.getByRole('button', { name: '收起全部', exact: true }).click();
  await expect(dialog.getByText('用户管理', { exact: true })).toHaveCount(0);
  await dialog.getByRole('button', { name: '展开全部', exact: true }).click();
  await dialog.getByRole('checkbox', { name: /用户管理（system:user:list）/ }).check();
  await dialog.getByRole('button', { name: '预览差集', exact: true }).click();
  await expect(dialog).toContainText('新增 25 项');
  // 保存后角色页会重新查询，旧会话须在这次首次请求失败。
  const refresh = page.waitForResponse((response) => response.url().includes('/system/role/page'));
  await dialog.getByRole('button', { name: '保存授权' }).click();
  await expect(dialog).toBeHidden();

  const expired = await refresh;
  expect((await expired.json()).code).toBe(1103);
  await expect(page).toHaveURL(/\/login\?.*reason=expired/);
  await submitLogin(page, operator);
  await expect(page).toHaveURL(/\/system\/role$/);

  await sidebar(page).getByRole('link', { name: '用户管理' }).click();
  await expect(page).toHaveURL(/\/system\/user$/);
  await page.getByRole('button', { name: '新建用户' }).click();
  dialog = page.getByRole('dialog');
  await dialog.getByLabel('用户名').fill(username);
  await dialog.locator('input[type="password"]').fill(userPassword);
  await dialog.getByLabel('昵称').fill(`E2E用户${suffix}`);
  await dialog.getByRole('button', { name: '保存', exact: true }).click();
  await expect(dialog).toBeHidden();
  await page.getByLabel('用户关键字').fill(username);
  await page.getByRole('button', { name: '查询', exact: true }).click();
  await expect(page.getByText(username, { exact: true })).toBeVisible();

  const userRow = page.getByRole('row').filter({ hasText: username });
  await userRow.getByRole('button', { name: '角色', exact: true }).click();
  dialog = page.getByRole('dialog');
  await dialog.getByRole('checkbox', { name: new RegExp(roleCode) }).check();
  await dialog.getByRole('button', { name: '保存', exact: true }).click();
  await expect(dialog).toBeHidden();

  await expect(page).toHaveURL(/\/login\?.*reason=expired/);
  await submitLogin(page, { tenantCode: businessTenant, username, password: userPassword });

  await expect(sidebar(page).getByRole('link', { name: '用户管理' })).toBeVisible();
  await expect(sidebar(page).getByRole('link', { name: '租户管理' })).toHaveCount(0);
  await expect(sidebar(page).getByRole('link', { name: '角色管理' })).toHaveCount(0);
  await expect(sidebar(page).getByRole('link', { name: '菜单管理' })).toHaveCount(0);
  await expect(sidebar(page).getByRole('link', { name: '产品包管理' })).toHaveCount(0);
  await expect(sidebar(page).getByRole('link', { name: '字典管理' })).toHaveCount(0);
  expect(uncaught).toEqual([]);
});
