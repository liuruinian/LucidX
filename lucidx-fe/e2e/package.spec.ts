import { expect, test, type Page } from '@playwright/test';
import { adminCredentials, login, logout, sidebar } from './helpers';

test('产品包管理：新建套餐、绑定租户、影响预览和跨窗口解绑同步', async ({ page }, info) => {
  test.setTimeout(90000);
  const suffix = 'plan' + info.retry;
  const packageCode = `e2e_pkg_${suffix}`;
  const packageName = `E2E套餐${suffix}`;
  const updatedPackageName = `${packageName}改`;
  const tenantCode = `e2epkg${suffix}`;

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

  // 保留另一窗口的旧列表，在租户管理解绑后从旧列表查阅企业。
  const snapshot = await page.context().newPage();
  await snapshot.goto('/system/package');
  const previous = snapshot.getByRole('row').filter({ hasText: packageCode });
  const binding = previous.getByRole('button', { name: /绑定的 1 家企业/ });
  await expect(binding).toBeVisible();
  await expect(previous.getByRole('button', { name: /^删除/ })).toBeDisabled();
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

  await binding.click();
  const subscribers = snapshot.getByRole('dialog', { name: '绑定租户' });
  await expect(subscribers).toContainText('目前未绑定任何企业');
  await subscribers.getByRole('button', { name: '关闭', exact: true }).click();
  await expect(previous).toContainText('未绑定');
  await expect(previous.getByRole('button', { name: '删除', exact: true })).toBeEnabled();
  await snapshot.close();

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
  await dialog.getByLabel('确认产品包编码', { exact: true }).fill(packageCode);
  await dialog.getByRole('button', { name: '确认删除', exact: true }).click();
  await expect(dialog).toBeHidden();
  await expect(page.getByRole('row').filter({ hasText: packageCode })).toHaveCount(0);
});

async function openPackages(page: Page) {
  await login(page, adminCredentials());
  await sidebar(page).getByRole('link', { name: '产品包管理', exact: true }).click();
  await expect(page.getByRole('heading', { name: '产品包管理', exact: true })).toBeVisible();
  await expect(page.locator('tbody td[data-column=packageCode]').first()).toBeVisible();
}
async function searchPackages(page: Page, text: string) {
  const input = page.getByLabel('产品包关键字');
  const response = page.waitForResponse((request) => {
    const url = new URL(request.url());
    return (
      url.pathname.endsWith('/system/package/page') &&
      url.searchParams.get('keyword') === (text.trim() || null)
    );
  });
  await input.fill(text);
  await input.press('Enter');
  const applied = await response;
  expect(new URL(applied.url()).searchParams.get('keyword')).toBe(text.trim() || null);
  await expect(page.locator('.lx-data-table__skeleton-row')).toHaveCount(0);
}
async function removePackage(page: Page, code: string) {
  const row = page.getByRole('row').filter({ hasText: code });
  const modal = page.getByRole('dialog');
  await row.getByRole('button', { name: '删除', exact: true }).click();
  const input = modal.getByLabel('确认产品包编码', { exact: true });
  await input.fill('wrong');
  const submit = modal.getByRole('button', { name: '确认删除', exact: true });
  await expect(submit).toBeDisabled();
  await input.fill(code);
  await submit.click();
  await expect(modal).toBeHidden();
  await expect(page.locator('.lx-data-table__skeleton-row')).toHaveCount(0);
  await expect(row).toHaveCount(0);
}

test('资源筛选保留路径和隐藏选择，取消按钮保留菜单，复制使用独立编码', async ({ page }, info) => {
  test.setTimeout(90000);
  const code = 'qa_precise_' + info.retry;
  const clone = 'qa_clone_' + info.retry;
  await openPackages(page);
  const dialog = page.getByRole('dialog');
  const submit = dialog.getByRole('button', { name: '创建产品包', exact: true });
  const item = page.getByRole('row').filter({ hasText: code });
  await page.getByRole('button', { name: '新建产品包', exact: true }).click();
  await dialog.getByLabel('产品包编码').fill(' ' + code + ' ');
  await dialog.getByLabel('产品包名称').fill('精选 A&B 50% ' + code);
  const menu = dialog.getByRole('checkbox', { name: '用户管理（system:user:list）' });
  await menu.check();
  await dialog.getByRole('button', { name: '展开 用户管理', exact: true }).click();
  await dialog.getByRole('checkbox', { name: '新建用户（system:user:create）' }).uncheck();
  await expect(dialog.locator('.tree-footer')).toContainText('已选 24 个资源');
  await expect(menu).toHaveJSProperty('indeterminate', true);
  await expect(menu).toHaveJSProperty('checked', true);
  await dialog.getByLabel('搜索产品包资源').fill('system:role:create');
  await expect(dialog.getByRole('switch', { name: '节点联动' })).toBeDisabled();
  await dialog.getByRole('button', { name: '全选匹配项' }).click();
  await expect(dialog.locator('.tree-footer')).toContainText('已选 26 个资源');
  await dialog.getByRole('button', { name: '反选匹配项' }).click();
  await expect(dialog.locator('.tree-footer')).toContainText('已选 24 个资源');
  await dialog.getByRole('button', { name: '重置筛选' }).click();
  await dialog.getByRole('button', { name: '清空', exact: true }).click();
  await dialog.getByRole('switch', { name: '节点联动' }).click();
  await menu.check();
  await dialog.getByRole('checkbox', { name: '角色管理（system:role:list）' }).check();
  await dialog.getByRole('switch', { name: '只看已选' }).click();
  await expect(dialog.getByRole('checkbox', { checked: true })).toHaveCount(2);
  await submit.click();
  await expect(dialog).toBeHidden();
  await expect(item).toContainText('2 菜单 · 0 按钮 · 0 接口');
  await searchPackages(page, '  精选 A&B 50% ' + code + '  ');
  await expect(page.locator('tbody tr')).toHaveCount(1);
  await item.getByRole('button', { name: '复制' }).click();
  await expect(dialog.getByLabel('产品包编码')).toHaveValue('');
  await expect(dialog.locator('.tree-footer')).toContainText('已选 2 个资源');
  await dialog.getByLabel('产品包编码').fill(clone);
  await dialog.getByLabel('产品包名称').fill('复制版 ' + info.retry);
  await submit.click();
  await expect(dialog).toBeHidden();
  await page.getByRole('button', { name: '查看新产品包' }).click();
  const copied = page.getByRole('row').filter({ hasText: clone });
  await expect(copied).toContainText('2 菜单 · 0 按钮 · 0 接口');
  await expect(copied).toContainText('未绑定');
  await removePackage(page, clone);
  await searchPackages(page, code);
  await removePackage(page, code);
});

test('列表和目录可重试，手机与桌面的详情均只读且无横向溢出', async ({ page }) => {
  await openPackages(page);
  const row = page.getByRole('row').filter({ hasText: 'saas_test' });
  const dialog = page.getByRole('dialog');
  await page.route('**/bff/api/system/package/page?*', (route) => route.abort('failed'), {
    times: 1,
  });
  await page.getByLabel('产品包关键字').fill('saas_test');
  await page.getByLabel('产品包关键字').press('Enter');
  await expect(page.getByRole('alert')).toContainText('列表加载失败');
  await expect(page.locator('tbody')).toHaveCount(0);
  await page.getByRole('button', { name: '重新加载' }).click();
  await expect(row).toBeVisible();
  await expect(page.locator('tbody tr')).toHaveCount(1);
  await page.route('**/bff/api/system/menu/tree', (route) => route.abort('failed'), { times: 1 });
  await row.getByRole('button', { name: '编辑', exact: true }).click();
  await expect(dialog.getByRole('button', { name: '保存产品包' })).toBeDisabled();
  await dialog.getByRole('button', { name: '重试', exact: true }).click();
  await expect(dialog.locator('.tree-footer')).toContainText('已选 13 个资源');
  await expect(dialog.getByRole('button', { name: '保存产品包' })).toBeDisabled();
  await dialog.getByRole('button', { name: '取消' }).click();
  await page.getByTestId('theme-toggle').click();
  for (const width of [1280, 1024, 390, 320]) {
    await page.setViewportSize({ width, height: 820 });
    const scroll = page.getByLabel('产品包列表，可横向滚动');
    expect(await scroll.evaluate((e) => e.scrollWidth <= e.clientWidth + 1)).toBe(true);
    expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(
      true,
    );
    await row.getByRole('button', { name: '详情' }).click();
    await expect(dialog.locator('.tree-footer')).toContainText('已选 13 个资源');
    await expect(dialog.getByRole('checkbox', { checked: true })).toHaveCount(13);
    await expect(dialog.getByRole('checkbox').first()).toBeDisabled();
    for (const selector of ['.lx-dialog__body', '.tree-scroll'])
      expect(
        await dialog.locator(selector).evaluate((e) => e.scrollWidth <= e.clientWidth + 1),
      ).toBe(true);
    await dialog.getByRole('button', { name: '关闭', exact: true }).click();
    await expect(dialog).toBeHidden();
  }
});

test('两窗口编辑核对原版本、已确认的影响和删除版本', async ({ page, context }, info) => {
  test.setTimeout(95000);
  const code = 'qa_change_' + info.retry;
  await openPackages(page);
  const modal = page.getByRole('dialog');
  const target = page.getByRole('row').filter({ hasText: code });
  await page.getByRole('button', { name: '新建产品包' }).click();
  await modal.getByLabel('产品包编码').fill(code);
  await modal.getByLabel('产品包名称').fill(code);
  await modal.getByRole('checkbox', { name: '用户管理（system:user:list）' }).check();
  await modal.getByRole('button', { name: '创建产品包' }).click();
  await expect(modal).toBeHidden();
  await expect(target).toBeVisible();
  const b = await context.newPage();
  try {
    await b.goto('/system/package');
    const other = b.getByRole('dialog');
    const patch = async (name: string) => {
      const item = b.getByRole('row').filter({ hasText: code });
      await item.getByRole('button', { name: '编辑' }).click();
      await other.getByLabel('产品包名称').fill(name);
      await other.getByRole('button', { name: '保存产品包' }).click();
      await expect(other).toBeHidden();
      await expect(item).toContainText(name);
    };
    await target.getByRole('button', { name: '编辑' }).click();
    await expect(modal.getByLabel('产品包名称')).toHaveValue(code);
    await patch('另一窗口的提交');
    await modal.getByLabel('产品包备注').fill('旧表单');
    await modal.getByRole('button', { name: '保存产品包' }).click();
    await expect(modal.getByRole('alert')).toContainText('已被其他操作修改');
    await modal.getByRole('button', { name: '重新读取产品包' }).click();
    await expect(modal.getByLabel('产品包名称')).toHaveValue('另一窗口的提交');
    await modal.getByRole('checkbox', { name: '角色管理（system:role:list）' }).check();
    await page.route('**/bff/api/system/package/impact-preview', (r) => r.abort('failed'), {
      times: 1,
    });
    await modal.getByRole('button', { name: '保存产品包' }).click();
    await expect(modal.getByRole('alert')).toBeVisible();
    await modal.getByRole('button', { name: '保存产品包' }).click();
    const impact = page.getByRole('dialog', { name: '确认同步产品包变更' });
    await expect(impact).toBeVisible();
    await patch('再次改名');
    await impact.getByRole('button', { name: '确认同步并保存' }).click();
    await expect(impact).toBeHidden();
    await expect(modal.getByRole('alert')).toContainText('已被其他操作修改');
    await modal.getByRole('button', { name: '取消' }).click();
    await page.getByRole('button', { name: '刷新产品包列表' }).click();
    await expect(target).toContainText('再次改名');
    await target.getByRole('button', { name: '删除', exact: true }).click();
    await modal.getByLabel('确认产品包编码').fill(code);
    await patch('最新版本');
    await modal.getByRole('button', { name: '确认删除' }).click();
    await expect(modal.getByRole('alert')).toContainText('已被其他操作修改');
    await modal.getByRole('button', { name: '取消' }).click();
  } finally {
    await b.close();
  }
  await searchPackages(page, code);
  await expect(target).toContainText('最新版本');
  await expect(target).toContainText('25 项资源');
  await removePackage(page, code);
});

test('交付开通后按企业核对回收影响，旧会话失效且扩容不自动加权', async ({
  page,
  browser,
}, info) => {
  test.setTimeout(120000);
  const operator = process.env.E2E_PROVISION_OPERATOR;
  if (!operator) throw new Error('缺少隔离开通操作员');
  const code = 'delivery_plan_' + info.retry;
  const company = 'package_company_' + info.retry;
  const admin = { tenantCode: company, username: 'manager', password: crypto.randomUUID() };
  await openPackages(page);
  const modal = page.getByRole('dialog');
  const target = page.getByRole('row').filter({ hasText: code });
  const users = modal.getByRole('checkbox', { name: '用户管理（system:user:list）' });
  const roles = modal.getByRole('checkbox', { name: '角色管理（system:role:list）' });
  await page.getByRole('button', { name: '新建产品包' }).click();
  await modal.getByLabel('产品包编码').fill(code);
  await modal.getByLabel('产品包名称').fill('交付授权验收 ' + info.retry);
  await users.check();
  await roles.check();
  await modal.getByRole('button', { name: '创建产品包' }).click();
  await expect(modal).toBeHidden();
  await expect(target).toBeVisible();
  const enterprise = await browser.newContext({ baseURL: new URL(page.url()).origin });
  try {
    const member = await enterprise.newPage();
    const form = member.getByRole('dialog');
    await login(member, { ...adminCredentials(), username: operator });
    await sidebar(member).getByRole('link', { name: '租户管理', exact: true }).click();
    await member.getByRole('button', { name: '开通租户', exact: true }).click();
    await form.getByLabel('租户编码').fill(company);
    await form.getByLabel('租户名称').fill('企业授权验收');
    await form.getByRole('combobox', { name: '开通产品包' }).click();
    await member.getByRole('option', { name: new RegExp(code) }).click();
    await form.getByLabel('组织名称').fill('企业总部');
    await form.getByLabel('管理员账号').fill(admin.username);
    await form.getByLabel('初始密码', { exact: true }).fill(admin.password);
    await form.getByLabel('确认密码', { exact: true }).fill(admin.password);
    await form.getByRole('button', { name: '确认开通' }).click();
    await expect(form).toBeHidden();
    await logout(member);
    await login(member, admin);
    const menu = (label: string) => sidebar(member).getByRole('link', { name: label, exact: true });
    await expect(menu('用户管理')).toBeVisible();
    await expect(menu('角色管理')).toBeVisible();
    await expect(menu('字典管理')).toHaveCount(0);
    await page.getByRole('button', { name: '刷新产品包列表' }).click();
    await expect(target.getByRole('button', { name: /^删除/ })).toBeDisabled();
    await target.getByRole('button', { name: /绑定的 1 家企业/ }).click();
    await expect(modal).toContainText(company);
    await modal.getByLabel('绑定企业关键字').fill('企业授权验收');
    await modal.getByRole('button', { name: '查询', exact: true }).click();
    await expect(modal).toContainText(company);
    await modal.getByRole('button', { name: '关闭', exact: true }).click();
    await target.getByRole('button', { name: '编辑', exact: true }).click();
    await modal.getByRole('button', { name: '展开全部' }).click();
    await modal.getByRole('checkbox', { name: '新建用户（system:user:create）' }).uncheck();
    await modal.getByRole('button', { name: '保存产品包' }).click();
    const confirm = page.getByRole('dialog', { name: '确认同步产品包变更' });
    await expect(confirm).toContainText('仍使用相同权限标识');
    await confirm.getByRole('button', { name: '取消' }).click();
    await expect(confirm).toBeHidden();
    await modal.getByRole('button', { name: '恢复原选择' }).click();
    await roles.uncheck();
    await modal.getByRole('checkbox', { name: '字典管理（system:dict:list）' }).check();
    await modal.getByRole('button', { name: '保存产品包' }).click();
    await expect(confirm).toContainText('13 行（1 个角色）');
    await expect(confirm).toContainText('+17 / -13');
    const save = confirm.getByRole('button', { name: '确认同步并保存' });
    await expect(save).toBeDisabled();
    await confirm.getByLabel('确认回收资源').check();
    await save.click();
    await expect(confirm).toBeHidden();
    await expect(modal).toBeHidden();
    await expect(target).toContainText('42 项资源');
    await menu('用户管理').click();
    await expect(member).toHaveURL(/\/login\?.*reason=expired/);
    await login(member, admin);
    await expect(menu('用户管理')).toBeVisible();
    await expect(menu('角色管理')).toHaveCount(0);
    await expect(menu('字典管理')).toHaveCount(0);
    await menu('用户管理').click();
    await expect(member.getByRole('heading', { name: '用户管理' })).toBeVisible();
  } finally {
    await enterprise.close();
  }
});
