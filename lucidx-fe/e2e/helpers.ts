import { expect, type Page } from '@playwright/test';

export interface Credentials {
  tenantCode: string;
  username: string;
  password: string;
}

export function adminCredentials(): Credentials {
  const password = process.env.E2E_PASSWORD;
  if (!password) throw new Error('缺少 E2E_PASSWORD 环境变量');
  return {
    tenantCode: process.env.E2E_TENANT_CODE ?? 'platform',
    username: process.env.E2E_USERNAME ?? 'admin',
    password,
  };
}

export async function login(page: Page, credentials: Credentials) {
  await page.goto('/login');
  await page.getByLabel('租户编码').fill(credentials.tenantCode);
  await page.getByLabel('用户名').fill(credentials.username);
  await page.locator('input[type="password"]').fill(credentials.password);
  await page.getByRole('button', { name: '登录', exact: true }).click();
  await page.waitForURL('**/workspace');
  await expect(page.locator('.basic-layout__sidebar')).toBeVisible();
}

export async function logout(page: Page) {
  await page.getByRole('button', { name: '退出登录', exact: true }).first().click();
  await page.waitForURL('**/login');
}

export function sidebar(page: Page) {
  return page.locator('.basic-layout__sidebar');
}
