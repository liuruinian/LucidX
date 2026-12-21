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
  await submitLogin(page, credentials);
  await page.waitForURL('**/workspace');
  await expect(page.locator('.basic-layout__sidebar')).toBeVisible();
}

export async function submitLogin(page: Page, credentials: Credentials) {
  await page.getByLabel('租户编码', { exact: true }).fill(credentials.tenantCode);
  await page.getByLabel('用户名', { exact: true }).fill(credentials.username);
  await page.getByLabel('密码', { exact: true }).fill(credentials.password);
  await page.getByRole('button', { name: '安全登录', exact: true }).click();
}

export async function logout(page: Page) {
  await page.getByRole('button', { name: '退出登录', exact: true }).first().click();
  await page.waitForURL('**/login');
}

export function sidebar(page: Page) {
  return page.locator('.basic-layout__sidebar');
}
