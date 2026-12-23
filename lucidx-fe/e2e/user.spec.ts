import { expect, type Page, test } from '@playwright/test';
import { adminCredentials, login, logout, sidebar, submitLogin } from './helpers';

function enterprise() {
  const tenantCode = process.env.E2E_BUSINESS_TENANT_CODE;
  if (!tenantCode) throw new Error('缺少隔离测试租户 E2E_BUSINESS_TENANT_CODE');
  return { ...adminCredentials(), tenantCode };
}

async function openUsers(page: Page) {
  await sidebar(page).getByRole('link', { name: '用户管理', exact: true }).click();
  await expect(page.getByRole('heading', { name: '用户管理', exact: true })).toBeVisible();
}

async function loginAgain(page: Page) {
  await expect(page).toHaveURL(/\/login\?.*reason=expired/);
  await submitLogin(page, enterprise());
  await expect(page).toHaveURL(/\/system\/user$/);
}

async function createUser(page: Page, username: string) {
  await page.getByRole('button', { name: '新建用户', exact: true }).click();
  const dialog = page.getByRole('dialog');
  await dialog.getByLabel('用户名', { exact: true }).fill(' ' + username + ' ');
  await dialog.getByLabel('密码', { exact: true }).fill(crypto.randomUUID());
  await dialog.getByLabel('昵称', { exact: true }).fill('临时验收成员');
  await dialog.getByRole('button', { name: '保存', exact: true }).click();
  await expect(dialog).toBeHidden();
  const row = page.getByRole('row').filter({ hasText: username });
  await expect(row).toBeVisible();
  return row;
}

test('平台按所属租户查询，只展示所选账号的详情和已绑定角色', async ({ page }) => {
  await login(page, adminCredentials());
  let release!: () => void;
  const firstPage = new Promise<void>((resolve) => {
    release = resolve;
  });
  await page.route(
    '**/bff/api/system/user/page?*',
    async (route) => {
      const response = await route.fetch();
      await firstPage;
      await route.fulfill({ response });
    },
    { times: 1 },
  );
  await openUsers(page);
  const search = page.getByLabel('用户关键字');
  await search.fill(enterprise().tenantCode);
  await search.press('Enter');
  const row = page
    .getByRole('row')
    .filter({ hasText: '企业管理员' })
    .filter({ hasText: enterprise().tenantCode });
  try {
    await expect(row).toBeVisible();
  } finally {
    release();
  }
  await expect(page.getByRole('row').filter({ hasText: '平台管理员' })).toHaveCount(0);
  for (const name of ['新建用户', '导出用户', '编辑', '重置密码', '删除', '组织归属', '企业身份']) {
    await expect(page.getByRole('button', { name, exact: true })).toHaveCount(0);
  }
  const dialog = page.getByRole('dialog');
  await row.getByRole('button', { name: '查看角色' }).click();
  await expect(dialog).toContainText('TENANT_ADMIN');
  await expect(dialog.getByRole('checkbox')).toHaveCount(0);
  await expect(dialog.getByRole('button', { name: '保存' })).toHaveCount(0);
  await dialog.getByRole('button', { name: '关闭', exact: true }).click();
  await row.getByRole('button', { name: '查看详情' }).click();
  await expect(dialog).toContainText(enterprise().tenantCode);
  await expect(dialog.getByText('无查看权限', { exact: true })).toHaveCount(2);
});

test('查询中断时隐藏过期的用户和分页，重试继续使用已提交的条件', async ({ page }) => {
  await login(page, enterprise());
  await openUsers(page);
  const admin = page.getByRole('row').filter({ hasText: '企业管理员' });
  await expect(admin).toBeVisible();
  await page.route('**/bff/api/system/user/page?*', (route) => route.abort('failed'), { times: 1 });
  const input = page.getByLabel('用户关键字');
  await input.fill('企业管理员');
  await input.press('Enter');
  await expect(page.getByRole('alert')).toContainText('用户列表加载失败');
  await expect(admin).toHaveCount(0);
  await expect(page.getByRole('navigation', { name: '分页' })).toHaveCount(0);
  await expect(page.getByRole('button', { name: '导出用户', exact: true })).toBeDisabled();
  await expect(page.getByRole('button', { name: '新建用户', exact: true })).toBeDisabled();
  await input.fill('尚未提交');
  await page.getByRole('button', { name: '重新加载', exact: true }).click();
  await expect(admin).toBeVisible();
  await expect(page.locator('tbody tr')).toHaveCount(1);
  await expect(input).toHaveValue('尚未提交');
  await expect(page.getByText(/未查询的条件/)).toBeVisible();
});

test('企业用户列表查询、导出与重置一致，窄屏可以操作且不会误删当前账号', async ({ page }) => {
  await login(page, enterprise());
  await openUsers(page);
  const admin = page.getByRole('row').filter({ hasText: '企业管理员' });
  await expect(admin.getByRole('button', { name: '删除', exact: true })).toBeDisabled();
  await admin.getByRole('button', { name: '编辑', exact: true }).click();
  await expect(page.getByRole('dialog').getByRole('combobox', { name: '用户状态' })).toBeDisabled();
  await page.getByRole('dialog').getByRole('button', { name: '取消' }).click();
  const search = page.getByLabel('用户关键字');
  await search.fill('  企业管理员  ');
  await search.press('Enter');
  await expect(page.locator('tbody tr')).toHaveCount(1);
  await search.fill('输入但尚未查询');
  await expect(page.getByText(/未查询的条件/)).toBeVisible();
  const file = page.waitForEvent('download');
  const response = page.waitForResponse((r) =>
    new URL(r.url()).pathname.endsWith('/system/user/export'),
  );
  await page.getByRole('button', { name: '导出用户', exact: true }).click();
  const result = await response;
  expect(new URL(result.url()).searchParams.get('keyword')).toBe('企业管理员');
  expect((await file).suggestedFilename()).toBe('users.csv');
  expect((await result.text()).trim().split(/\r?\n/)).toHaveLength(2);
  await page.getByRole('button', { name: '重置', exact: true }).click();
  await expect(search).toHaveValue('');
  for (const width of [1280, 1024, 390, 320]) {
    await page.setViewportSize({ width, height: 844 });
    const scroll = page.getByLabel('用户列表，可横向滚动');
    expect(await scroll.evaluate((el) => el.scrollWidth <= el.clientWidth + 1)).toBe(true);
    expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(
      true,
    );
    if (width <= 390) {
      for (const label of ['邮箱', '手机号', '主部门', '岗位']) {
        await expect(admin.getByText(label, { exact: true })).toBeVisible();
      }
      const positions = await admin
        .locator('[data-column="actions"] button')
        .evaluateAll((nodes) => nodes.map((el) => el.getBoundingClientRect().top));
      expect(positions.filter((y) => y === positions.at(-1)).length).toBeGreaterThan(1);
    }
  }
  await page.getByTestId('theme-toggle').click();
  await admin.getByRole('button', { name: '角色', exact: true }).click();
  const dialog = page.getByRole('dialog');
  await expect(dialog.locator('.selected')).toContainText('TENANT_ADMIN');
  await expect(dialog.getByRole('button', { name: '保存', exact: true })).toBeDisabled();
  expect(
    await dialog.locator('.lx-dialog__body').evaluate((el) => el.scrollWidth <= el.clientWidth + 1),
  ).toBe(true);
});

test('角色读取异常可恢复，修改资料、绑定身份、重置密码、停用、删除与重新登录', async ({
  page,
}, info) => {
  test.setTimeout(120_000);
  const actor = enterprise();
  const username = 'qa.profile.' + info.retry;
  await login(page, actor);
  await openUsers(page);
  const row = await createUser(page, username);
  const dialog = page.getByRole('dialog');
  const action = async (name: string) => row.getByRole('button', { name, exact: true }).click();
  const submit = async (name: string) => dialog.getByRole('button', { name, exact: true }).click();
  await action('编辑');
  await expect(dialog.getByLabel('用户名', { exact: true })).toBeDisabled();
  await dialog.getByLabel('昵称', { exact: true }).fill('资料更新验收 50% · A&B+C');
  await submit('保存');
  await expect(row).toContainText('资料更新验收 50% · A&B+C');
  const search = page.getByLabel('用户关键字');
  await search.fill('%');
  await search.press('Enter');
  await expect(page.locator('tbody tr')).toHaveCount(1);
  const csv = page.waitForResponse((r) =>
    new URL(r.url()).pathname.endsWith('/system/user/export'),
  );
  await page.getByRole('button', { name: '导出用户', exact: true }).click();
  const text = await (await csv).text();
  expect(text.trim().split(/\r?\n/)).toHaveLength(2);
  expect(text).toContain(username);
  await search.fill('A&B+C');
  const applied = page.waitForResponse((r) =>
    new URL(r.url()).pathname.endsWith('/system/user/page'),
  );
  await search.press('Enter');
  await applied;
  await expect(row).toBeVisible();
  await page.getByRole('button', { name: '重置', exact: true }).click();
  await expect(page.getByRole('row').filter({ hasText: '企业管理员' })).toBeVisible();

  await page.route('**/bff/api/system/user/*?view=roles', (r) => r.abort('failed'), { times: 1 });
  await action('角色');
  await expect(dialog.getByRole('alert')).toBeVisible();
  await expect(dialog.getByRole('button', { name: '保存', exact: true })).toBeDisabled();
  await submit('重试');
  await expect(dialog.getByLabel('搜索角色')).toBeVisible();
  await submit('取消');

  await action('企业身份');
  await dialog.getByLabel('issuer', { exact: true }).fill('https://identity.example.org');
  await dialog.getByLabel('subject', { exact: true }).fill('isolated+A&B-' + username);
  await submit('绑定企业身份');
  await page.setViewportSize({ width: 320, height: 844 });
  await submit('解绑');
  const target = dialog.locator('.oidc-list__meta');
  const confirm = dialog.locator('.unbind-confirm');
  await expect(confirm).toBeVisible();
  expect(await target.evaluate((el) => el.clientWidth)).toBeGreaterThan(160);
  expect(
    await dialog.locator('.lx-dialog__body').evaluate((el) => el.scrollWidth <= el.clientWidth + 1),
  ).toBe(true);
  await submit('取消');
  await submit('解绑');
  await submit('确认解绑');
  await expect(dialog.getByText('该用户尚未绑定企业身份。')).toBeVisible();
  await submit('关闭');
  await page.setViewportSize({ width: 1280, height: 844 });

  await action('重置密码');
  const next = crypto.randomUUID();
  await dialog.getByLabel('新密码', { exact: true }).fill(next);
  await dialog.getByLabel('确认新密码', { exact: true }).fill(crypto.randomUUID());
  await submit('确认重置');
  await expect(dialog.getByRole('alert')).toContainText('不一致');
  await dialog.getByLabel('确认新密码', { exact: true }).fill(next);
  await submit('确认重置');
  await expect(dialog).toBeHidden();
  await logout(page);
  await login(page, { ...actor, username, password: next });
  await expect(sidebar(page).getByRole('link', { name: '用户管理' })).toHaveCount(0);
  await logout(page);
  await login(page, actor);
  await openUsers(page);
  await action('编辑');
  await dialog.getByRole('combobox', { name: '用户状态' }).click();
  await page.getByRole('option', { name: '停用', exact: true }).click();
  await submit('保存');
  await loginAgain(page);
  await page.getByRole('combobox', { name: '用户状态' }).click();
  await page.getByRole('option', { name: '停用', exact: true }).click();
  await page.getByRole('button', { name: '查询', exact: true }).click();
  await expect(row).toContainText('停用');
  await action('删除');
  await expect(dialog).toContainText(username);
  await submit('取消');
  await expect(row).toBeVisible();
  await action('删除');
  await submit('确认删除');
  await loginAgain(page);
  await expect(row).toHaveCount(0);
});
