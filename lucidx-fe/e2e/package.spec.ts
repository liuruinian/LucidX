import { expect, test } from '@playwright/test';
import { adminCredentials, login, sidebar } from './helpers';

test('产品包管理：新建套餐、绑定租户、影响预览同步与清理', async ({ page }) => {
  const suffix = `${Date.now()}`.slice(-8);
  const packageCode = `e2e_pkg_${suffix}`;
  const packageName = `E2E套餐${suffix}`;
  const updatedPackageName = `${packageName}改`;
  const tenantCode = `e2epkg${suffix}`;

  page.on('dialog', (dialog) => void dialog.accept());

  await login(page, adminCredentials());
  await sidebar(page).getByRole('link', { name: '产品包管理' }).click();
  await expect(page.getByRole('heading', { name: '产品包管理' })).toBeVisible();
  await expect(page).toHaveURL(/\/system\/package$/);

  // 新建产品包：只展示企业可用目录/菜单，勾选用户管理
  await page.getByRole('button', { name: '新建产品包', exact: true }).click();
  let dialog = page.getByRole('dialog');
  await expect(dialog).toBeVisible();
  await dialog.getByLabel('产品包编码').fill(packageCode);
  await dialog.getByLabel('产品包名称').fill(packageName);
  await dialog.getByLabel('产品包备注').fill('E2E 产品包');
  await expect(dialog.getByText('系统管理', { exact: true })).toBeVisible();
  await expect(dialog.getByText('用户管理', { exact: true })).toBeVisible();
  await expect(dialog.getByText('新建用户', { exact: true })).toHaveCount(0);
  await expect(dialog.getByText('租户管理', { exact: true })).toHaveCount(0);
  await dialog.getByRole('button', { name: '展开全部', exact: true }).click();
  await expect(dialog.getByText('用户管理', { exact: true })).toBeVisible();
  await expect(dialog.getByText('新建用户', { exact: true })).toBeVisible();
  await dialog.getByRole('button', { name: '收起全部', exact: true }).click();
  await expect(dialog.getByText('用户管理', { exact: true })).toHaveCount(0);
  await dialog.getByRole('button', { name: '展开全部', exact: true }).click();
  await dialog.getByRole('checkbox', { name: /用户管理（system:user:list）/ }).check();
  await dialog.getByRole('button', { name: '创建产品包', exact: true }).click();
  await expect(dialog).toBeHidden();

  await page.getByLabel('产品包关键字').fill(packageCode);
  await page.getByRole('button', { name: '查询', exact: true }).click();
  let packageRow = page.getByRole('row').filter({ hasText: packageCode });
  await expect(packageRow).toBeVisible();
  await expect(packageRow).toContainText('1 菜单 · 12 按钮 · 12 接口');

  // 新建租户并配置产品包
  await sidebar(page).getByRole('link', { name: '租户管理' }).click();
  await page.getByRole('button', { name: '新建租户', exact: true }).click();
  dialog = page.getByRole('dialog');
  await dialog.getByLabel('租户编码').fill(tenantCode);
  await dialog.getByLabel('租户名称').fill(`E2E租户${suffix}`);
  await dialog.getByLabel('联系人').fill('测试联系人');
  await dialog.getByLabel('联系电话').fill('13800000000');
  await dialog.getByLabel('绑定域名').fill(`e2e-${suffix}.example.com`);
  await dialog.getByRole('button', { name: '保存', exact: true }).click();
  await expect(dialog).toBeHidden();

  await page.getByLabel('租户关键字').fill(tenantCode);
  await page.getByRole('button', { name: '查询', exact: true }).click();
  let tenantRow = page.getByRole('row').filter({ hasText: tenantCode });
  await expect(tenantRow).toBeVisible();
  await expect(tenantRow).toContainText('测试联系人');
  await expect(tenantRow).toContainText(`e2e-${suffix}.example.com`);

  await tenantRow.getByRole('button', { name: '产品包', exact: true }).click();
  dialog = page.getByRole('dialog');
  await expect(dialog).toContainText('租户产品包配置');
  await dialog.getByRole('combobox', { name: '产品包' }).click();
  await page.getByRole('option', { name: new RegExp(packageName) }).click();
  await expect(dialog).toContainText('变更后权限池');
  await expect(dialog).toContainText('用户管理');
  await expect(dialog).toContainText('25 个资源');
  await expect(dialog.getByText('新建用户', { exact: true })).toHaveCount(0);
  await dialog.getByRole('button', { name: '展开全部', exact: true }).click();
  await expect(dialog.getByText('新建用户', { exact: true })).toBeVisible();
  await dialog.getByRole('button', { name: '收起全部', exact: true }).click();
  await expect(dialog.getByText('用户管理', { exact: true })).toHaveCount(0);
  await dialog.getByRole('button', { name: '展开全部', exact: true }).click();
  await dialog.getByRole('button', { name: '提交', exact: true }).click();
  await expect(dialog).toBeHidden();
  await expect(tenantRow).toContainText(packageName);

  // 绑定期间禁止删除套餐
  await sidebar(page).getByRole('link', { name: '产品包管理' }).click();
  await page.getByLabel('产品包关键字').fill(packageCode);
  await page.getByRole('button', { name: '查询', exact: true }).click();
  packageRow = page.getByRole('row').filter({ hasText: packageCode });
  await expect(packageRow.getByRole('button', { name: /^删除 .*已绑定 1 个租户/ })).toBeDisabled();

  // 编辑套餐增加角色管理：保存前展示影响确认并同步租户权限池
  await packageRow.getByRole('button', { name: '编辑', exact: true }).click();
  dialog = page.getByRole('dialog');
  await dialog.getByLabel('产品包名称').fill(updatedPackageName);
  await dialog.getByRole('checkbox', { name: /角色管理（system:role:list）/ }).check();
  await dialog.getByRole('button', { name: '保存产品包', exact: true }).click();
  const impactDialog = page.getByRole('dialog', { name: '确认同步产品包变更' });
  await expect(impactDialog).toBeVisible();
  await expect(impactDialog).toContainText('受影响租户');
  await impactDialog.getByRole('button', { name: '确认同步并保存', exact: true }).click();
  await expect(impactDialog).toBeHidden();
  await expect(dialog).toBeHidden();
  await expect(packageRow).toContainText(updatedPackageName);
  await expect(packageRow).toContainText('2 菜单 · 16 按钮 · 20 接口');

  // 解绑租户产品包并清理
  await sidebar(page).getByRole('link', { name: '租户管理' }).click();
  await page.getByLabel('租户关键字').fill(tenantCode);
  await page.getByRole('button', { name: '查询', exact: true }).click();
  tenantRow = page.getByRole('row').filter({ hasText: tenantCode });
  await tenantRow.getByRole('button', { name: '产品包', exact: true }).click();
  dialog = page.getByRole('dialog');
  await dialog.getByRole('combobox', { name: '产品包' }).click();
  await page.getByRole('option', { name: '未绑定产品包' }).click();
  await expect(dialog).toContainText('目标：清空产品包');
  await expect(dialog.getByRole('button', { name: '提交', exact: true })).toBeDisabled();
  await dialog.getByRole('checkbox', { name: '确认回收权限' }).check();
  await dialog.getByRole('button', { name: '提交', exact: true }).click();
  await expect(dialog).toBeHidden();
  await expect(tenantRow).toContainText('未绑定');

  await tenantRow.getByRole('button', { name: '删除', exact: true }).click();
  await dialog.getByLabel('确认租户编码', { exact: true }).fill(tenantCode);
  await dialog.getByRole('button', { name: '确认删除', exact: true }).click();
  await expect(dialog).toBeHidden();
  await expect(page.getByRole('row').filter({ hasText: tenantCode })).toHaveCount(0);

  await sidebar(page).getByRole('link', { name: '产品包管理' }).click();
  await page.getByLabel('产品包关键字').fill(packageCode);
  await page.getByRole('button', { name: '查询', exact: true }).click();
  packageRow = page.getByRole('row').filter({ hasText: packageCode });
  await packageRow.getByRole('button', { name: '删除', exact: true }).click();
  await expect(page.getByRole('row').filter({ hasText: packageCode })).toHaveCount(0);
});
