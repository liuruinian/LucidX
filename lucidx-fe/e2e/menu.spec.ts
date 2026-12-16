import { expect, test } from '@playwright/test';
import { adminCredentials, login, sidebar } from './helpers';

test('菜单管理：树表浏览、筛选、类型感知新建、编辑与清理', async ({ page }) => {
  const suffix = `${Date.now()}`.slice(-8);
  const dirName = `E2E演示目录${suffix}`;
  const menuName = `E2E演示菜单${suffix}`;
  const updatedMenuName = `${menuName}改`;
  const buttonName = `E2E演示按钮${suffix}`;

  await page.setViewportSize({ width: 1440, height: 900 });
  await login(page, adminCredentials());
  await sidebar(page).getByRole('link', { name: '菜单管理' }).click();
  await expect(page.getByRole('heading', { name: '菜单管理' })).toBeVisible();
  await expect(page).toHaveURL(/\/system\/menu$/);

  // 默认展开目录、折叠菜单；展开菜单后接口行为与只读操作正确
  const systemRow = page.getByRole('row').filter({ hasText: '系统管理' });
  const tenantRow = page.getByRole('row').filter({ hasText: '租户管理' });
  await expect(systemRow).toBeVisible();
  await expect(tenantRow).toBeVisible();
  await expect(page.getByRole('row').filter({ hasText: '租户分页' })).toHaveCount(0);

  await tenantRow.getByRole('button', { name: '展开 租户管理', exact: true }).click();
  const tenantApiRow = page.getByRole('row').filter({ hasText: '租户分页' });
  const tenantButtonRow = page.getByRole('row', { name: /^新建租户 按钮/ });
  await expect(tenantApiRow).toBeVisible();
  await expect(tenantButtonRow).toBeVisible();
  await expect(tenantButtonRow.getByRole('button', { name: '新增下级', exact: true })).toHaveCount(
    0,
  );
  await expect(tenantRow.getByRole('button', { name: /^删除 租户管理/ })).toBeDisabled();
  await tenantRow.getByRole('button', { name: '收起 租户管理', exact: true }).click();

  // 搜索保留祖先上下文并可重置
  await page.getByLabel('搜索资源').fill('API Key');
  await expect(page.getByTestId('resource-count')).toContainText('符合');
  await expect(page.locator('.resource-context-tag').first()).toBeVisible();
  await page.getByRole('button', { name: '重置筛选', exact: true }).click();
  await expect(page.getByTestId('resource-count')).not.toContainText('符合');

  // 新建根目录
  await page.getByRole('button', { name: '新建资源', exact: true }).click();
  let dialog = page.getByRole('dialog');
  await expect(dialog).toBeVisible();
  await expect(dialog.locator('#resource-type')).toContainText('目录（DIR）');
  await dialog.locator('#resource-code').fill(`e2e:dir:${suffix}`);
  await dialog.locator('#resource-name').fill(dirName);
  await dialog.getByRole('button', { name: '创建资源', exact: true }).click();
  await expect(dialog).toBeHidden();

  const dirRow = page.getByRole('row').filter({ hasText: dirName });
  await expect(dirRow).toBeVisible();

  // 从目录新增下级：默认菜单并按菜单字段校验
  await dirRow.getByRole('button', { name: '新增下级', exact: true }).click();
  dialog = page.getByRole('dialog');
  await expect(dialog.locator('#resource-type')).toContainText('菜单（MENU）');
  await expect(dialog.locator('#resource-route')).toBeVisible();
  await expect(dialog.locator('#resource-component')).toBeVisible();
  await dialog.locator('#resource-code').fill(`e2e:menu:${suffix}`);
  await dialog.locator('#resource-name').fill(menuName);
  await dialog.locator('#resource-perms').fill(`system:e2e:${suffix}:list`);
  await dialog.locator('#resource-route').fill(`/system/e2e-${suffix}`);
  await dialog.locator('#resource-component').fill('system/e2e/index');
  await dialog.getByRole('button', { name: '创建资源', exact: true }).click();
  await expect(dialog).toBeHidden();

  const menuRow = page.getByRole('row').filter({ hasText: menuName });
  await expect(menuRow).toBeVisible();

  // 从菜单新增按钮：默认按钮且不显示路由字段
  await menuRow.getByRole('button', { name: '新增下级', exact: true }).click();
  dialog = page.getByRole('dialog');
  await expect(dialog.locator('#resource-type')).toContainText('按钮（BUTTON）');
  await expect(dialog.locator('#resource-route')).toHaveCount(0);
  await dialog.locator('#resource-code').fill(`e2e:button:${suffix}`);
  await dialog.locator('#resource-name').fill(buttonName);
  await dialog.locator('#resource-perms').fill(`system:e2e:${suffix}:create`);
  await dialog.getByRole('button', { name: '创建资源', exact: true }).click();
  await expect(dialog).toBeHidden();

  const childRow = page.getByRole('row').filter({ hasText: buttonName });
  await expect(childRow).toBeVisible();
  await expect(childRow.getByRole('button', { name: '新增下级', exact: true })).toHaveCount(0);

  // 编辑菜单名称
  await menuRow.getByRole('button', { name: '编辑', exact: true }).click();
  dialog = page.getByRole('dialog');
  await dialog.locator('#resource-name').fill(updatedMenuName);
  await dialog.getByRole('button', { name: '保存修改', exact: true }).click();
  await expect(dialog).toBeHidden();
  const updatedMenuRow = page.getByRole('row').filter({ hasText: updatedMenuName });
  await expect(updatedMenuRow).toBeVisible();

  // 依次清理：按钮 → 菜单 → 目录
  await childRow.getByRole('button', { name: '删除', exact: true }).click();
  dialog = page.getByRole('dialog');
  await expect(dialog).toContainText('删除资源');
  await dialog.getByRole('button', { name: '删除', exact: true }).click();
  await expect(dialog).toBeHidden();
  await expect(page.getByRole('row').filter({ hasText: buttonName })).toHaveCount(0);

  await updatedMenuRow.getByRole('button', { name: '删除', exact: true }).click();
  dialog = page.getByRole('dialog');
  await dialog.getByRole('button', { name: '删除', exact: true }).click();
  await expect(dialog).toBeHidden();
  await expect(page.getByRole('row').filter({ hasText: updatedMenuName })).toHaveCount(0);

  await dirRow.getByRole('button', { name: '删除', exact: true }).click();
  dialog = page.getByRole('dialog');
  await dialog.getByRole('button', { name: '删除', exact: true }).click();
  await expect(dialog).toBeHidden();
  await expect(page.getByRole('row').filter({ hasText: dirName })).toHaveCount(0);
});
