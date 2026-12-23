import { expect, test, type Page } from '@playwright/test';
import { adminCredentials, login, sidebar } from './helpers';

async function openTenants(page: Page, operator = false) {
  const credentials = adminCredentials();
  if (operator && !process.env.E2E_PROVISION_OPERATOR) throw new Error('缺少隔离测试交付操作员');
  await login(page, {
    ...credentials,
    username: operator ? process.env.E2E_PROVISION_OPERATOR! : credentials.username,
  });
  await sidebar(page).getByRole('link', { name: '租户管理', exact: true }).click();
  await expect(page.getByRole('heading', { name: '租户管理', exact: true })).toBeVisible();
  await expect(page.getByRole('row').filter({ hasText: '平台租户' }).first()).toBeVisible();
}

async function query(page: Page, keyword: string) {
  const input = page.getByLabel('租户关键字');
  await input.fill(keyword);
  const result = page.waitForResponse((r) =>
    new URL(r.url()).pathname.endsWith('/system/tenant/page'),
  );
  await input.press('Enter');
  const response = await result;
  expect(new URL(response.url()).searchParams.get('keyword')).toBe(keyword.trim() || null);
  expect(response.status()).toBe(200);
  await expect(page.locator('.lx-data-table__skeleton-row')).toHaveCount(0);
}

async function createEnterprise(page: Page, code: string, name = '验收 A&B 90% ' + code) {
  await page.getByRole('button', { name: '新建租户', exact: true }).click();
  const modal = page.getByRole('dialog');
  await expect(modal).toContainText('不会创建管理员');
  await modal.getByLabel('租户编码', { exact: true }).fill(' ' + code + ' ');
  await modal.getByLabel('租户名称', { exact: true }).fill(name);
  await modal.getByLabel('联系人', { exact: true }).fill('测试联系人');
  await modal.getByLabel('账号额度', { exact: true }).fill('5');
  await modal.getByLabel('过期时间', { exact: true }).fill('2099-06-12');
  await modal.getByRole('button', { name: '保存', exact: true }).click();
  await expect(modal).toBeHidden();
  const row = page.getByRole('row').filter({ hasText: code });
  await expect(row).toBeVisible();
  return row;
}

async function removeEnterprise(page: Page, code: string) {
  const row = page.getByRole('row').filter({ hasText: code });
  await row.getByRole('button', { name: '删除', exact: true }).click();
  const modal = page.getByRole('dialog');
  const confirm = modal.getByRole('button', { name: '确认删除', exact: true });
  await modal.getByLabel('确认租户编码').fill('incorrect');
  await expect(confirm).toBeDisabled();
  await modal.getByLabel('确认租户编码').fill(code);
  await confirm.click();
  await expect(modal).toBeHidden();
  await expect(row).toHaveCount(0);
}

test('长租户名称和编码在窄屏弹窗内可完整核对，关闭操作始终可达', async ({ page }, info) => {
  await openTenants(page);
  const code = ('qa_long_' + info.retry).padEnd(64, 'x');
  const row = await createEnterprise(page, code, 'T'.repeat(128));
  const modal = page.getByRole('dialog');
  await page.setViewportSize({ width: 320, height: 640 });
  for (const caption of ['查看详情', '停用', '删除', '产品包']) {
    await row.getByRole('button', { name: caption, exact: true }).click();
    const header = modal.locator('.lx-dialog__header');
    await expect(header).toContainText(code);
    expect(await header.evaluate((el) => el.scrollWidth <= el.clientWidth + 1)).toBe(true);
    const close = modal.getByRole('button', { name: '关闭窗口', exact: true });
    await expect(close).toBeInViewport({ ratio: 1 });
    await close.click();
    await expect(modal).toBeHidden();
  }
  await removeEnterprise(page, code);
});

test('受权操作员可以开通企业，无菜单权限时仍可查看换包数量', async ({ page }) => {
  await openTenants(page, true);
  await expect(page.getByRole('button', { name: '开通租户', exact: true })).toBeVisible();
  const target = page.getByRole('row').filter({ hasText: '集成测试租户' });
  for (const name of ['编辑', '删除', '停用'])
    await expect(target.getByRole('button', { name, exact: true })).toHaveCount(0);
  let directoryCalls = 0;
  page.on('request', (request) => {
    if (new URL(request.url()).pathname.endsWith('/system/menu/tree')) directoryCalls++;
  });
  await target.getByRole('button', { name: '产品包', exact: true }).click();
  const modal = page.getByRole('dialog');
  await modal.getByRole('combobox', { name: '产品包' }).click();
  await page.getByRole('option', { name: /saas_test/ }).click();
  await expect(modal).toContainText('当前账号无菜单目录查看权限');
  await expect(modal).toContainText('变更后权限池');
  expect(directoryCalls).toBe(0);
  await modal.getByRole('button', { name: '取消', exact: true }).click();
});

test('平台租户保护、列表中断恢复和企业关联预检在桌面和手机均可操作', async ({ page }) => {
  await openTenants(page);
  const platform = page.getByRole('row').filter({ hasText: '平台租户' });
  for (const label of ['停用', '删除', '产品包'])
    await expect(platform.getByRole('button', { name: label, exact: true })).toHaveCount(0);
  await expect(page.getByRole('button', { name: '开通租户', exact: true })).toHaveCount(0);
  const modal = page.getByRole('dialog');
  await platform.getByRole('button', { name: '编辑', exact: true }).click();
  await expect(modal.getByText('平台租户长期有效')).toBeVisible();
  await expect(modal.locator('[type=date]')).toHaveCount(0);
  await modal.getByRole('button', { name: '取消', exact: true }).click();
  const input = page.getByLabel('租户关键字');
  await page.route('**/bff/api/system/tenant/page?*', (route) => route.abort('failed'), {
    times: 1,
  });
  await input.fill('fixture');
  await input.press('Enter');
  await expect(page.getByRole('alert')).toContainText('列表加载失败');
  await expect(page.locator('tbody tr')).toHaveCount(0);
  await page.getByRole('button', { name: '重新加载', exact: true }).click();
  const target = page.getByRole('row').filter({ hasText: '集成测试租户' });
  await expect(target).toBeVisible();
  await expect(page.locator('tbody tr')).toHaveCount(1);
  for (const width of [1440, 1280, 1024, 768, 390, 320]) {
    await page.setViewportSize({ width, height: 820 });
    const scroll = page.getByLabel('租户列表，可横向滚动');
    expect(await scroll.evaluate((el) => el.scrollWidth <= el.clientWidth + 1)).toBe(true);
    expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(
      true,
    );
    if (width === 1280)
      expect(await target.evaluate((el) => getComputedStyle(el).display)).toBe('table-row');
    if (width <= 390) await expect(target.getByText('到期日', { exact: true })).toBeVisible();
  }
  await page.getByTestId('theme-toggle').click();
  await target.getByRole('button', { name: '删除', exact: true }).click();
  await expect(modal.getByRole('alert')).toContainText('用户账号');
  await expect(modal.getByRole('button', { name: '确认删除' })).toBeDisabled();
  await modal.getByRole('button', { name: '取消', exact: true }).click();
  await target.getByRole('button', { name: '编辑' }).click();
  const date = modal.getByLabel('过期时间', { exact: true });
  await expect(date).toBeVisible();
  expect(await date.evaluate((el) => el.clientWidth >= el.parentElement!.clientWidth - 2)).toBe(
    true,
  );
  await modal.getByLabel('账号额度', { exact: true }).fill('1');
  await modal.getByRole('button', { name: '保存', exact: true }).click();
  await expect(modal.getByRole('alert')).toContainText('额度');
});

test('企业资料、中文与符号查询、额度、有效期、启停及物理删除按确认结果生效', async ({
  page,
}, info) => {
  test.setTimeout(90_000);
  await openTenants(page);
  const code = 'qa_tenant_change_' + info.retry;
  const row = await createEnterprise(page, code);
  const dialog = page.getByRole('dialog');
  const inDialog = (name: string) => dialog.getByRole('button', { name, exact: true }).click();
  const act = (name: string) => row.getByRole('button', { name, exact: true }).click();
  await expect(row).toContainText('0 / 5');
  await expect(row).toContainText('2099-06-12');
  for (const term of ['验收 A&B 90% ' + code, '  ' + code.toUpperCase() + '  ']) {
    await query(page, term);
    await expect(page.locator('tbody tr')).toHaveCount(1);
    await expect(row).toBeVisible();
  }
  await act('编辑');
  const date = dialog.getByLabel('过期时间', { exact: true });
  await expect(date).toHaveValue('2099-06-12');
  await expect(dialog.getByLabel('租户编码', { exact: true })).toBeDisabled();
  await dialog.getByLabel('账号额度', { exact: true }).fill('1.5');
  await inDialog('保存');
  await expect(dialog.getByRole('alert')).toContainText('额度');
  await dialog.getByLabel('账号额度', { exact: true }).fill('');
  await date.fill('2001-02-03');
  await inDialog('保存');
  await expect(dialog.getByRole('alert')).toContainText('已过');
  await dialog.getByLabel('确认设置过去的日期').check();
  await inDialog('保存');
  await expect(dialog).toBeHidden();
  await expect(row).toContainText('已过期');
  const validity = page.getByRole('combobox', { name: '租户有效期' });
  await validity.click();
  await page.getByRole('option', { name: '已过期', exact: true }).click();
  await query(page, code);
  await expect(row).toBeVisible();
  await validity.click();
  await page.getByRole('option', { name: '长期有效', exact: true }).click();
  await query(page, code);
  await expect(row).toHaveCount(0);
  await page.getByRole('button', { name: '重置', exact: true }).click();
  await expect(validity).toContainText('全部有效期');
  await act('编辑');
  await inDialog('清空日期');
  await inDialog('保存');
  await expect(dialog).toBeHidden();
  await expect(row).toContainText('长期有效');
  await expect(row).toContainText('不限');
  await act('停用');
  await expect(dialog).toContainText('重新登录');
  await inDialog('取消');
  await expect(row.getByRole('button', { name: '停用', exact: true })).toBeVisible();
  await act('停用');
  const changed = page.waitForResponse(
    (r) => r.request().method() === 'PUT' && new URL(r.url()).pathname.endsWith('/status'),
  );
  await inDialog('确认停用');
  const response = await changed;
  expect(response.status()).toBe(200);
  expect((await response.json()).code).toBe(0);
  await expect(dialog).toBeHidden();
  await expect(row.getByRole('button', { name: '启用', exact: true })).toBeVisible();
  await page.getByRole('combobox', { name: '租户状态' }).click();
  await page.getByRole('option', { name: '停用', exact: true }).click();
  await page.getByRole('button', { name: '查询', exact: true }).click();
  await act('启用');
  await inDialog('确认启用');
  await expect(dialog).toBeHidden();
  await expect(page.getByText(/没有匹配的租户/)).toBeVisible();
  await page.getByRole('button', { name: '重置', exact: true }).click();
  await removeEnterprise(page, code);
});

test('另一窗口更新资料后，平台旧窗口不得覆盖资料或误删租户', async ({ page, context }, info) => {
  await openTenants(page);
  const code = 'qa_tenant_revision_' + info.retry;
  const row = await createEnterprise(page, code);
  const modal = page.getByRole('dialog');
  const other = await context.newPage();
  try {
    await other.goto('/system/tenant');
    const changeContact = async (name: string) => {
      await other
        .getByRole('row')
        .filter({ hasText: code })
        .getByRole('button', { name: '编辑', exact: true })
        .click();
      const edit = other.getByRole('dialog');
      await edit.getByLabel('联系人', { exact: true }).fill(name);
      await edit.getByRole('button', { name: '保存', exact: true }).click();
      await expect(edit).toBeHidden();
      await expect(other.getByRole('row').filter({ hasText: code })).toContainText(name);
    };
    await row.getByRole('button', { name: '编辑', exact: true }).click();
    await expect(modal.getByLabel('联系人', { exact: true })).toHaveValue('测试联系人');
    await changeContact('新资料');
    await modal.getByLabel('联系人', { exact: true }).fill('过期的资料');
    await modal.getByRole('button', { name: '保存', exact: true }).click();
    await expect(modal.getByRole('alert')).toContainText('已变化');
    await modal.getByRole('button', { name: '重新读取资料' }).click();
    await expect(modal.getByLabel('联系人', { exact: true })).toHaveValue('新资料');
    await modal.getByRole('button', { name: '取消', exact: true }).click();
    await row.getByRole('button', { name: '删除', exact: true }).click();
    await modal.getByLabel('确认租户编码').fill(code);
    await changeContact('再次更新');
    await modal.getByRole('button', { name: '确认删除' }).click();
    await expect(modal.getByRole('alert')).toContainText('已变化');
    await modal.getByRole('button', { name: '取消', exact: true }).click();
  } finally {
    await other.close();
  }
  await query(page, code);
  await expect(row).toContainText('再次更新');
  await removeEnterprise(page, code);
});

test('换包预览失败、旧预览冲突时不提交错误的套餐，解绑要求明确确认', async ({
  page,
  context,
}, info) => {
  test.setTimeout(90_000);
  await openTenants(page);
  const code = 'qa_tenant_package_' + info.retry;
  const row = await createEnterprise(page, code);
  const modal = page.getByRole('dialog');
  const submit = modal.getByRole('button', { name: '提交', exact: true });
  const open = async () => {
    await row.getByRole('button', { name: '产品包', exact: true }).click();
    await expect(modal.getByText('配置未变更')).toBeVisible();
  };
  await open();
  await expect(submit).toBeDisabled();
  await page.route('**/bff/api/system/tenant/*/package/preview', (r) => r.abort('failed'), {
    times: 1,
  });
  await modal.getByRole('combobox', { name: '产品包' }).click();
  await page.getByRole('option', { name: /saas_test/ }).click();
  await expect(modal.getByRole('alert')).toBeVisible();
  await expect(modal.getByText('变更后权限池')).toHaveCount(0);
  await expect(submit).toBeDisabled();
  await modal.getByRole('button', { name: '重试预览' }).click();
  await expect(modal.getByText(/目标套餐/)).toBeVisible();
  await submit.click();
  await expect(modal).toBeHidden();
  await expect(row).toContainText('文件与通知验收包');
  await row.getByRole('button', { name: '删除', exact: true }).click();
  await expect(modal.getByRole('alert')).toContainText('请先解绑');
  await modal.getByRole('button', { name: '取消', exact: true }).click();
  await open();
  await modal.getByRole('button', { name: '清空', exact: true }).click();
  await expect(modal.getByText(/目标：清空产品包/)).toBeVisible();
  await expect(submit).toBeDisabled();
  await modal.getByLabel('确认回收权限').check();
  const second = await context.newPage();
  try {
    await second.goto('/system/tenant');
    const other = second.getByRole('dialog');
    await second
      .getByRole('row')
      .filter({ hasText: code })
      .getByRole('button', { name: '产品包', exact: true })
      .click();
    await expect(other.getByText('配置未变更')).toBeVisible();
    await other.getByRole('button', { name: '清空', exact: true }).click();
    await other.getByLabel('确认回收权限').check();
    await other.getByRole('button', { name: '提交', exact: true }).click();
    await expect(other).toBeHidden();
    await submit.click();
    await expect(modal.getByRole('alert')).toContainText('已变化');
    await expect(submit).toBeDisabled();
    await modal.getByRole('button', { name: '重试', exact: true }).click();
    await expect(modal.getByText('配置未变更')).toBeVisible();
    await expect(submit).toBeDisabled();
    await modal.getByRole('button', { name: '取消', exact: true }).click();
  } finally {
    await second.close();
  }
  await removeEnterprise(page, code);
});
