import { expect, test } from '@playwright/test';
import { adminCredentials, login, sidebar } from './helpers';

test('登录后侧栏按权限渲染，硬刷新仍保持动态路由', async ({ page }) => {
  await login(page, adminCredentials());

  await expect(sidebar(page).getByRole('link', { name: '租户管理' })).toBeVisible();
  await expect(sidebar(page).getByRole('link', { name: '用户管理' })).toBeVisible();
  await expect(sidebar(page).getByRole('link', { name: '角色管理' })).toBeVisible();
  await expect(sidebar(page).getByRole('link', { name: '菜单管理' })).toBeVisible();
  await expect(sidebar(page).getByRole('link', { name: '产品包管理' })).toBeVisible();
  await expect(sidebar(page).getByRole('link', { name: '字典管理' })).toBeVisible();

  await page.reload();
  await expect(page).toHaveURL(/\/workspace$/);
  await expect(sidebar(page).getByRole('link', { name: '用户管理' })).toBeVisible();
});
