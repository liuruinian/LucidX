import { readFile } from 'node:fs/promises';

import { expect, test, type Download, type Page } from '@playwright/test';
import { adminCredentials, login, logout, sidebar } from './helpers';

function businessUser() {
  const code = process.env.E2E_BUSINESS_TENANT_CODE;
  if (!code) {
    throw new Error('缺少隔离企业租户 E2E_BUSINESS_TENANT_CODE');
  }
  const admin = adminCredentials();
  return {
    tenantCode: code,
    username: process.env.E2E_BUSINESS_USERNAME ?? admin.username,
    password: process.env.E2E_BUSINESS_PASSWORD ?? admin.password,
  };
}

async function enter(page: Page, name: string) {
  await sidebar(page).getByRole('link', { name, exact: true }).click();
  await expect(page.getByRole('heading', { name, exact: true })).toBeVisible();
}

async function downloaded(download: Download) {
  expect(await download.failure()).toBeNull();
  return readFile(await download.path());
}

test('开通重试返回同一租户，首位管理员能收取欢迎消息，企业间文件隔离', async ({ page }) => {
  const credentials = adminCredentials();
  const operator = process.env.E2E_PROVISION_OPERATOR;
  if (!operator) {
    throw new Error('缺少隔离开通操作员 E2E_PROVISION_OPERATOR');
  }
  const tenantCode = `onboard${Date.now()}`;
  const user = { tenantCode, username: 'manager', password: crypto.randomUUID() };
  await login(page, { ...credentials, username: operator });
  await enter(page, '租户管理');
  await page.getByRole('button', { name: '开通租户', exact: true }).click();
  const dialog = page.getByRole('dialog');
  await dialog.getByLabel('租户编码').fill(tenantCode);
  await dialog.getByLabel('租户名称').fill('验收企业');
  await dialog.getByRole('combobox', { name: '开通产品包' }).click();
  await page.getByRole('option', { name: /文件与通知验收包/ }).click();
  await dialog.getByLabel('组织名称').fill('企业总部');
  await dialog.getByLabel('管理员账号').fill(user.username);
  await dialog.getByLabel('初始密码').fill(user.password);
  await dialog.getByLabel('确认密码', { exact: true }).fill(crypto.randomUUID());
  await dialog.getByRole('button', { name: '确认开通' }).click();
  await expect(dialog.getByRole('alert')).toContainText('不一致');
  await dialog.getByLabel('确认密码', { exact: true }).fill(user.password);

  const endpoint = '**/bff/api/system/tenant/provision';
  let id = '';
  let requestId = '';
  // 请求实际提交到 System，通过丢弃首次响应模拟客户端无法确认结果。
  await page.route(
    endpoint,
    async (route) => {
      const response = await route.fetch();
      const first = await response.json();
      expect(first.code).toBe(0);
      id = first.data.tenantId;
      requestId = route.request().headers()['idempotency-key'];
      await route.abort('failed');
    },
    { times: 1 },
  );
  await dialog.getByRole('button', { name: '确认开通' }).click();
  await expect(dialog.getByRole('alert')).toBeVisible();
  const repeated = page.waitForResponse(endpoint);
  await dialog.getByRole('button', { name: '确认开通' }).click();
  const replay = await repeated;
  expect(id).toMatch(/^[1-9]\d+$/);
  expect(replay.request().headers()['idempotency-key']).toBe(requestId);
  expect((await replay.json()).data.tenantId).toBe(id);
  await expect(dialog).toBeHidden();
  await logout(page);

  await login(page, user);
  await expect(sidebar(page).getByRole('link', { name: '租户管理' })).toHaveCount(0);
  await enter(page, '消息中心');
  await expect(async () => {
    await page.getByRole('button', { name: '刷新', exact: true }).click();
    await expect(page.getByText('租户已开通', { exact: true })).toHaveCount(1, { timeout: 1000 });
  }).toPass({ timeout: 15_000 });
  await page.getByRole('button', { name: '标为已读', exact: true }).click();
  await expect(page.getByText('已读', { exact: true })).toBeVisible();

  await enter(page, '文件管理');
  const content = Buffer.alloc(4 * 1024 * 1024, 65);
  const upload = page.waitForResponse('**/bff/api/system/file');
  await page.getByLabel('选择文件').setInputFiles({
    name: '企业资料.txt',
    mimeType: 'text/plain',
    buffer: content,
  });
  const result = await (await upload).json();
  expect(result.code).toBe(0);
  const fileId = result.data.id;
  expect(fileId).toMatch(/^[1-9]\d+$/);
  const row = page.getByRole('row').filter({ hasText: '企业资料.txt' });
  const download = page.waitForEvent('download');
  await row.getByRole('button', { name: '下载' }).click();
  const saved = await download;
  expect(saved.suggestedFilename()).toBe('企业资料.txt');
  expect((await downloaded(saved)).equals(content)).toBe(true);
  await logout(page);

  await login(page, businessUser());
  await enter(page, '文件管理');
  await expect(page.getByText('暂无文件')).toBeVisible();
  const hidden = await page.request.get(`/bff/api/system/file/${fileId}/download`);
  const absent = await page.request.get('/bff/api/system/file/1/download');
  const hiddenResult = await hidden.json();
  const missingResult = await absent.json();
  expect(hidden.status()).toBe(absent.status());
  expect(hiddenResult.code).toBe(1002);
  expect(hiddenResult.msg).toBe(missingResult.msg);
  await logout(page);

  await login(page, user);
  await enter(page, '文件管理');
  await row.getByRole('button', { name: '删除' }).click();
  await dialog.getByRole('button', { name: '确认删除' }).click();
  await expect(page.getByText('暂无文件')).toBeVisible();
  await logout(page);
});

test('生成的资产页支持增改查删、整批验证、脱敏导出和审计查询', async ({ page }) => {
  const code = `it${Date.now()}`;
  await login(page, businessUser());
  await enter(page, '资产管理');
  await page.getByRole('button', { name: '新建资产' }).click();
  const dialog = page.getByRole('dialog');
  await dialog.getByLabel('资产编号').fill(code);
  await dialog.getByLabel('资产名称').fill('资产设备');
  await dialog.getByLabel('联系邮箱').fill('owner@example.org');
  await dialog.getByRole('button', { name: '保存', exact: true }).click();
  const row = page.getByRole('row').filter({ hasText: code });
  await expect(row).toContainText('资产设备');
  await expect(row).toContainText('*');
  await expect(row).not.toContainText('owner@example.org');

  await row.getByRole('button', { name: '编辑' }).click();
  await expect(dialog.getByLabel('联系邮箱')).toHaveValue('');
  await dialog.getByLabel('资产名称').fill('设备变更');
  await dialog.getByRole('button', { name: '保存', exact: true }).click();
  await expect(row).toContainText('设备变更');
  await expect(row).toContainText('*');

  const imported = `bulk${Date.now()}`;
  const header = 'code,name,quantity,enabled\n';
  const first = `${imported},=1+1,3,true`;
  await page.getByRole('button', { name: '导入资产' }).click();
  const input = dialog.getByLabel('资产数据文件');
  await input.setInputFiles({
    name: 'rejected.csv',
    mimeType: 'text/csv',
    buffer: Buffer.from(`${header}${first}\n${imported},重复,4,false`),
  });
  await dialog.getByRole('button', { name: '开始导入' }).click();
  await expect(dialog.getByRole('alert')).toContainText('第 3 行');
  await input.setInputFiles({
    name: 'accepted.csv',
    mimeType: 'text/csv',
    buffer: Buffer.from(header + first),
  });
  await dialog.getByRole('button', { name: '开始导入' }).click();
  await expect(dialog).toBeHidden();
  await expect(page.getByText(imported, { exact: true })).toBeVisible();

  for (const format of ['CSV', 'XLSX']) {
    await page.getByRole('button', { name: '导出资产' }).click();
    const pending = page.waitForEvent('download');
    await dialog.getByRole('button', { name: `下载 ${format}` }).click();
    const contents = await downloaded(await pending);
    if (format === 'CSV') {
      const csv = contents.toString('utf8');
      expect(csv).toContain("'=1+1");
      expect(csv).toContain('*');
      expect(csv).not.toContain('owner@example.org');
    } else {
      expect(contents.subarray(0, 2).toString()).toBe('PK');
    }
  }

  await page.getByLabel('筛选资产编号').fill(code);
  await page.getByRole('button', { name: '查询', exact: true }).click();
  await expect(page.getByText(imported, { exact: true })).toBeHidden();
  await row.getByRole('button', { name: '删除' }).click();
  await dialog.getByRole('button', { name: '确认删除' }).click();
  await expect(page.getByText('没有匹配的资产')).toBeVisible();

  await enter(page, '审计记录');
  await page.getByLabel('操作标识').fill('system:asset:export');
  await expect(async () => {
    await page.getByRole('button', { name: '查询', exact: true }).click();
    const event = page.getByRole('row').filter({ hasText: 'system:asset:export' });
    await expect(event.first()).toContainText('成功', { timeout: 1000 });
  }).toPass({ timeout: 20_000 });
  await logout(page);
});
