import { expect, test } from '@playwright/test';
import { adminCredentials, login, sidebar } from './helpers';

test('菜单管理：修改当前菜单同步标题和地址，隐藏后返回工作台', async ({ page }, testInfo) => {
  await login(page, adminCredentials());
  const sidebarLink = (name: string) => sidebar(page).getByRole('link', { name, exact: true });
  await sidebarLink('菜单管理').click();
  const code = 'e2e:menu:alias:' + testInfo.retry;
  const path = '/system/menu-alias-' + testInfo.retry;
  const name = '菜单入口回归' + testInfo.retry;
  await page
    .getByRole('row')
    .filter({ hasText: '系统管理' })
    .getByRole('button', { name: '新增下级' })
    .click();
  const dialog = page.getByRole('dialog');
  await dialog.locator('#resource-name').fill(name);
  await dialog.locator('#resource-code').fill(code);
  await dialog.locator('#resource-route').fill(path);
  await dialog.locator('#resource-component').fill('system/menu/index');
  await dialog.getByRole('button', { name: '创建资源' }).click();
  await sidebarLink(name).click();
  await expect(page).toHaveURL(path);
  const item = page.getByRole('row').filter({ hasText: code });
  const crumb = page.locator('.basic-layout__crumb');
  await item.getByRole('button', { name: '编辑' }).click();
  await dialog.locator('#resource-name').fill(name + '改');
  await dialog.getByRole('button', { name: '保存修改' }).click();
  await expect(crumb).toHaveText(name + '改', { timeout: 4000 });
  await item.getByRole('button', { name: '编辑' }).click();
  await dialog.locator('#resource-route').fill(path + '-updated');
  await dialog.getByRole('button', { name: '保存修改' }).click();
  await expect(page).toHaveURL(path + '-updated');
  await item.getByRole('button', { name: '编辑' }).click();
  await dialog.getByRole('switch', { name: '导航可见' }).click();
  await dialog.getByRole('button', { name: '保存修改' }).click();
  await expect(page).toHaveURL('/workspace');
  await expect(sidebarLink(name + '改')).toHaveCount(0);
  await sidebarLink('菜单管理').click();
  await item.getByRole('button', { name: '删除', exact: true }).click();
  await expect(dialog).toContainText(code);
  await dialog.getByRole('button', { name: '删除', exact: true }).click();
  await expect(item).toHaveCount(0);
});

test('菜单管理：接口排序校验、停用筛选及删除确认', async ({ page }, testInfo) => {
  await login(page, adminCredentials());
  await sidebar(page).getByRole('link', { name: '菜单管理' }).click();
  const tenant = page.getByRole('row').filter({ hasText: '租户管理' });
  await tenant.getByRole('button', { name: '新增下级' }).click();
  const dialog = page.getByRole('dialog');
  await dialog.locator('#resource-type').click();
  await page.getByRole('option', { name: '接口（API）' }).click();
  const sort = dialog.locator('#resource-sort');
  await sort.fill('-5');
  await sort.blur();
  await expect(sort).toHaveValue('-5', { timeout: 2000 });
  await expect(sort).toHaveAttribute('aria-invalid', 'true');
  const code = 'e2e:menu:api:' + testInfo.retry;
  await sort.fill('9999');
  await dialog.locator('#resource-name').fill('回归接口');
  await dialog.locator('#resource-code').fill(code);
  await dialog.locator('#resource-perms').fill('e2e:menu:modify');
  await dialog.locator('#resource-method').click();
  await page.getByRole('option', { name: 'PATCH' }).click();
  await dialog.locator('#resource-pattern').fill('/e2e/menu/{id}');
  await dialog.getByRole('button', { name: '创建资源' }).click();
  const item = page.getByRole('row').filter({ hasText: code });
  await expect(item).toContainText('平台');
  await expect(item).toContainText('PATCH');
  await expect(item).toBeInViewport();
  await item.getByRole('button', { name: '编辑' }).click();
  await dialog.locator('#resource-status').click();
  await page.getByRole('option', { name: '停用', exact: true }).click();
  await dialog.getByRole('button', { name: '保存修改' }).click();
  await expect(item).toContainText('停用');
  await page.getByRole('combobox', { name: '资源状态' }).click();
  await page.getByRole('option', { name: '停用', exact: true }).click();
  await expect(item).toBeVisible();
  await expect(tenant.getByRole('button', { name: /^删除 租户管理/ })).toBeDisabled();
  await item.getByRole('button', { name: '删除', exact: true }).click();
  await dialog.getByRole('button', { name: '取消' }).click();
  await expect(item).toBeVisible();
  await item.getByRole('button', { name: '删除', exact: true }).click();
  await dialog.getByRole('button', { name: '删除', exact: true }).click();
  await expect(item).toHaveCount(0);
  await expect(page.getByRole('combobox', { name: '资源状态' })).toContainText('停用');
});

test('菜单管理：父节点搜索保留空格，键盘选择和输入法确认不误提交', async ({ page }) => {
  await login(page, adminCredentials());
  await sidebar(page).getByRole('link', { name: '菜单管理' }).click();
  await page.getByRole('button', { name: '新建资源' }).click();
  const dialog = page.getByRole('dialog');
  const parent = dialog.locator('#resource-parent');
  await parent.click();
  const input = page.getByRole('textbox', { name: '搜索选项' });
  await input.click();
  await input.pressSequentially('API Key');
  await expect(input).toHaveValue('API Key', { timeout: 2000 });
  await expect(page.getByRole('option')).toHaveCount(1);
  await input.dispatchEvent('keydown', { key: 'Enter', isComposing: true });
  await expect(input).toBeVisible();
  await input.press('Enter');
  await expect(parent).toContainText('系统管理 / API Key');
  await expect(dialog.locator('#resource-type')).toContainText('按钮');
  await parent.click();
  await input.fill('租户管理');
  await input.press('ArrowDown');
  await page.keyboard.press('Enter');
  await expect(parent).toContainText('系统管理 / 租户管理');
  await expect(dialog.locator('#resource-scope')).toContainText('平台专属');
  await expect(dialog.getByRole('alert')).toHaveCount(0);
  await dialog.getByRole('button', { name: '取消' }).click();
});

test('菜单管理：窄屏操作可达，搜索可以定位到原树，重复路由不会提交', async ({ page }) => {
  await page.setViewportSize({ width: 1280, height: 720 });
  await login(page, adminCredentials());
  await sidebar(page).getByRole('link', { name: '菜单管理' }).click();
  const tree = page.getByLabel('资源树，可横向滚动');
  const tenant = page.getByRole('row').filter({ hasText: '租户管理' });
  const edit = tenant.getByRole('button', { name: '编辑', exact: true });
  await expect(tenant).toBeVisible();
  for (const width of [1280, 1152, 1024, 390, 320]) {
    await page.setViewportSize({ width, height: 820 });
    await expect(edit).toBeInViewport({ ratio: 1, timeout: 2500 });
    expect(await tree.evaluate((el) => el.scrollWidth <= el.clientWidth + 1)).toBe(true);
  }
  await page.setViewportSize({ width: 390, height: 844 });
  await page.getByLabel('搜索资源').fill('tenant/page');
  await tree.getByRole('button', { name: '在树中定位 租户分页' }).click();
  await expect(page.getByLabel('搜索资源')).toHaveValue('');
  await expect(tree.getByRole('button', { name: '收起 租户管理' })).toBeVisible();
  await expect(tree.getByRole('row').filter({ hasText: '租户分页' })).toBeInViewport();
  await edit.click();
  const dialog = page.getByRole('dialog');
  await dialog.locator('#resource-route').fill('/system/user');
  await dialog.locator('#resource-route').blur();
  await expect(dialog.locator('#resource-route-error')).toContainText('用户管理');
  await dialog.getByRole('button', { name: '取消' }).click();
});

test('菜单管理：平台下级继承范围，筛选复位后回到原处，短屏可看到校验提示', async ({ page }) => {
  await page.setViewportSize({ width: 1280, height: 640 });
  await login(page, adminCredentials());
  await sidebar(page).getByRole('link', { name: '菜单管理' }).click();
  const tree = page.getByLabel('资源树，可横向滚动');
  const tenantRow = page.getByRole('row').filter({ hasText: '租户管理' });
  const dialog = page.getByRole('dialog');
  await tenantRow.getByRole('button', { name: '新增下级' }).click();
  await expect(dialog.locator('#resource-scope')).toContainText('平台专属');
  await expect(dialog.locator('#resource-scope')).toBeDisabled();
  await dialog.locator('#resource-type').click();
  await expect(page.getByRole('option')).toHaveText(['按钮（BUTTON）', '接口（API）']);
  await page.keyboard.press('Escape');
  await dialog.getByRole('button', { name: '取消' }).click();

  await page.getByRole('button', { name: '展开全部' }).click();
  const endRow = page.getByRole('row').filter({ hasText: '租户交付授权' }).first();
  await endRow.scrollIntoViewIfNeeded();
  const offset = await tree.evaluate((element) => element.scrollTop);
  expect(offset).toBeGreaterThan(0);
  await page.getByLabel('搜索资源').fill('tenant/page');
  await expect(tree.locator('mark').filter({ hasText: 'tenant/page' })).toBeVisible();
  await page.getByRole('button', { name: '重置筛选' }).click();
  await expect.poll(() => tree.evaluate((element) => element.scrollTop)).toBe(offset);
  await expect(endRow).toBeInViewport();

  await page.getByRole('button', { name: '新建资源' }).click();
  await dialog.locator('#resource-name').fill('重复编码验证');
  await dialog.locator('#resource-code').fill('system');
  await dialog.locator('#resource-sort').fill('500');
  await dialog.getByRole('button', { name: '创建资源' }).click();
  await expect(dialog.getByRole('alert')).toContainText('资源编码已存在');
  await expect(dialog.getByRole('alert')).toBeInViewport();
  await dialog.locator('#resource-code').fill('example:corrected');
  await expect(dialog.getByRole('alert')).toHaveCount(0);
  await page.mouse.click(10, 10);
  await expect(dialog.locator('#resource-code')).toHaveValue('example:corrected');
  await dialog.getByRole('button', { name: '取消' }).click();
});

test('菜单管理：在筛选中新增可导航菜单，定位后编辑和删除同步到侧栏', async ({ page }, testInfo) => {
  const suffix = String(testInfo.retry);
  const name = '菜单交互回归' + suffix;
  const path = '/system/menu-regression-' + suffix;
  await page.setViewportSize({ width: 1366, height: 768 });
  await login(page, adminCredentials());
  await sidebar(page).getByRole('link', { name: '菜单管理' }).click();
  const search = page.getByLabel('搜索资源');
  await search.fill('租户分页');
  const systemRow = page.getByRole('row').filter({ hasText: '系统管理' });
  await systemRow.getByRole('button', { name: '新增下级' }).click();
  const dialog = page.getByRole('dialog');
  await dialog.locator('#resource-name').fill(name);
  await dialog.locator('#resource-code').fill('e2e:menu:nav:' + suffix);
  await dialog.locator('#resource-route').fill(path);
  await dialog.locator('#resource-component').fill('system/user/index');
  await dialog.locator('#resource-sort').fill('9999');
  await dialog.getByRole('button', { name: '创建资源' }).click();
  await expect(dialog).toBeHidden();
  await expect(search).toHaveValue('租户分页');
  await page.getByRole('button', { name: '清除筛选并定位' }).click();
  const item = page.getByRole('row').filter({ hasText: name });
  await expect(item).toBeInViewport();
  await expect(sidebar(page).getByRole('link', { name, exact: true })).toHaveAttribute(
    'href',
    path,
  );
  await item.getByRole('button', { name: '编辑' }).click();
  await dialog.locator('#resource-name').fill(name + '改');
  await dialog.getByRole('button', { name: '保存修改' }).click();
  await expect(sidebar(page).getByRole('link', { name: name + '改' })).toBeVisible();
  await expect(item).toBeInViewport();
  await item.getByRole('button', { name: '删除', exact: true }).click();
  await dialog.getByRole('button', { name: '删除', exact: true }).click();
  await expect(item).toHaveCount(0);
  await expect(sidebar(page).getByRole('link', { name })).toHaveCount(0);
});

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
