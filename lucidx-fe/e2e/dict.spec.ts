import { readFile } from 'node:fs/promises';
import { expect, test, type Page } from '@playwright/test';
import { adminCredentials, login, sidebar } from './helpers';

test('字典类型、字典项、批量启停与导入导出全链路', async ({ page }, info) => {
  const suffix = 'normal_' + info.retry;
  const typeCode = `e2e_dict_${suffix}`;
  const typeName = `E2E字典${suffix}`;
  const label = `E2E项${suffix}`;
  const value = `E2E_${suffix}`;
  const admin = adminCredentials();

  await login(page, admin);
  await sidebar(page).getByRole('link', { name: '字典管理' }).click();

  await expect(page.getByRole('button', { name: /租户状态/ })).toBeVisible();
  await expect(page.getByRole('button', { name: /数据范围/ })).toBeVisible();

  await page.getByRole('button', { name: '新建类型', exact: true }).click();
  let dialog = page.getByRole('dialog');
  await dialog.getByLabel('类型编码').fill(typeCode);
  await dialog.getByLabel('类型名称').fill(typeName);
  await dialog.getByRole('button', { name: '保存', exact: true }).click();
  await expect(dialog).toBeHidden();
  await expect(page.getByRole('heading', { name: typeName })).toBeVisible();

  await page.getByRole('button', { name: '导入 CSV', exact: true }).click();
  dialog = page.getByRole('dialog');
  const csv = `typeCode,label,value,sortNo,status,remark\n${typeCode},${label},${value},1,ACTIVE,E2E导入\n`;
  await dialog.locator('input[type="file"]').setInputFiles({
    name: 'dict.csv',
    mimeType: 'text/csv',
    buffer: Buffer.from(csv, 'utf8'),
  });
  await dialog.getByRole('button', { name: '开始导入', exact: true }).click();
  await expect(dialog.getByText(/新增 1/)).toBeVisible();
  await dialog.getByRole('button', { name: '关闭', exact: true }).click();

  const row = page.getByRole('row').filter({ hasText: value });
  await expect(row).toBeVisible();
  await row.getByRole('checkbox').check();

  const downloadPromise = page.waitForEvent('download');
  await page.getByRole('button', { name: '导出所选范围', exact: true }).click();
  const download = await downloadPromise;
  expect(download.suggestedFilename()).toContain(typeCode);

  await page.getByRole('button', { name: '批量停用', exact: true }).click();
  await expect(dialog).toContainText(value);
  await dialog.getByRole('button', { name: '确认停用' }).click();
  await expect(dialog).toBeHidden();
  await expect(row.getByText('停用', { exact: true })).toBeVisible();

  await row.getByRole('button', { name: '删除', exact: true }).click();
  dialog = page.getByRole('dialog');
  await dialog.getByRole('button', { name: '确认', exact: true }).click();
  await expect(dialog).toBeHidden();
  await expect(row).toHaveCount(0);

  await page.getByRole('button', { name: '删除类型', exact: true }).click();
  dialog = page.getByRole('dialog');
  await dialog.getByRole('button', { name: '确认', exact: true }).click();
  await expect(dialog).toBeHidden();
  await expect(page.getByRole('heading', { name: typeName })).toHaveCount(0);
});

async function openDict(page: Page, enterprise = false) {
  const user = adminCredentials();
  if (enterprise) {
    const tenant = process.env.E2E_BUSINESS_TENANT_CODE;
    if (!tenant) throw new Error('缺少隔离企业');
    user.tenantCode = tenant;
  }
  await login(page, user);
  await sidebar(page).getByRole('link', { name: '字典管理', exact: true }).click();
  await expect(page.locator('tbody td[data-column=label]').first()).toBeVisible();
}

async function createType(page: Page, code: string) {
  const dialog = page.getByRole('dialog');
  await page.getByRole('button', { name: '新建类型', exact: true }).click();
  await dialog.getByLabel('类型编码').fill(code);
  await dialog.getByLabel('类型名称').fill(code);
  await dialog.getByRole('button', { name: '保存', exact: true }).click();
  await expect(dialog).toBeHidden();
  await expect(page.getByRole('heading', { name: code, exact: true })).toBeVisible();
  await expect(page.getByText(/该类型暂无字典项/)).toBeVisible();
}

async function csv(page: Page, action: string) {
  const pending = page.waitForEvent('download');
  await page.getByRole('button', { name: action, exact: true }).click();
  const file = await pending;
  const data = await readFile(await file.path(), 'utf8');
  return data
    .replace(/^\uFEFF/, '')
    .trimEnd()
    .split(/\r?\n/);
}

async function selectCsv(page: Page, content: string) {
  const dialog = page.getByRole('dialog');
  await dialog.locator('input[type=file]').setInputFiles({
    name: 'batch.csv',
    mimeType: 'text/csv',
    buffer: Buffer.from('typeCode,label,value,sortNo,status,remark\n' + content, 'utf8'),
  });
  await dialog.getByRole('button', { name: '开始导入' }).click();
}

test('内置类型联动、查询与勾选导出各自限定范围，失败后隐藏旧行', async ({ page }) => {
  await openDict(page);
  const table = page.locator('tbody');
  const rows = table.getByRole('row');
  await page.getByRole('button', { name: /租户状态/ }).click();
  await expect(rows).toHaveCount(2);
  await expect(table).toContainText('DISABLED');
  await expect(table).not.toContainText('SELF');
  await rows.filter({ hasText: 'ACTIVE' }).getByRole('checkbox').check();
  await expect(page.getByRole('button', { name: '批量删除' })).toHaveCount(0);
  const single = await csv(page, '导出所选范围');
  expect(single).toHaveLength(2);
  expect(single[1]).toContain('ACTIVE');
  expect(single[1]).not.toContain('DISABLED');
  const search = page.getByLabel('搜索字典项');
  await search.fill('查无此值');
  const complete = await csv(page, '导出查询结果');
  expect(complete).toHaveLength(3);
  expect(complete.join('')).not.toContain('data_scope');
  await search.press('Enter');
  await expect(page.getByText('没有匹配的字典项', { exact: false })).toBeVisible();
  await expect(page.getByRole('button', { name: '批量停用' })).toHaveCount(0);
  await page.getByRole('button', { name: '重置', exact: true }).click();
  await expect(rows).toHaveCount(2);
  await page.route('**/bff/api/system/dict/page**', (route) => route.abort('failed'), { times: 1 });
  await page.getByRole('button', { name: /数据范围/ }).click();
  await expect(page.getByRole('alert')).toContainText('字典项加载失败');
  await expect(rows).toHaveCount(0);
  await page.getByRole('button', { name: '重新加载' }).click();
  await expect(table).toContainText('SELF');
  await expect(table).not.toContainText('DISABLED');
  await page.getByLabel('搜索字典类型').fill('没有对应类型');
  await expect(rows).toHaveCount(0);
  await expect(page.getByRole('button', { name: '新建字典项' })).toBeDisabled();
  await page.getByRole('button', { name: '显示全部类型' }).click();
  await expect(rows).toHaveCount(2);
});

test('企业只读全局字典，窄屏可查详情且列表没有横向溢出', async ({ page }) => {
  await openDict(page, true);
  const body = page.locator('tbody');
  for (const action of ['新建类型', '编辑类型', '新建字典项', '导入 CSV', '编辑', '删除']) {
    await expect(page.getByRole('button', { name: action, exact: true })).toHaveCount(0);
  }
  for (const width of [1280, 768, 390, 320]) {
    await page.setViewportSize({ width, height: 810 });
    await expect(body).toBeVisible();
    const metrics = await page
      .locator('.lx-data-table__scroll')
      .evaluate((el) => [
        el.scrollWidth - el.clientWidth,
        document.documentElement.scrollWidth - window.innerWidth,
      ]);
    expect(metrics).toEqual([0, 0]);
  }
  await body.getByRole('button', { name: '详情', exact: true }).first().click();
  const dialog = page.getByRole('dialog');
  await expect(dialog).toContainText('字典项状态');
  await expect(dialog.getByRole('button', { name: '保存' })).toHaveCount(0);
  await dialog.getByRole('button', { name: '关闭', exact: true }).click();
  await body.getByRole('checkbox').first().check();
  await expect(page.getByRole('button', { name: '批量停用' })).toHaveCount(0);
  expect(await csv(page, '导出所选范围')).toHaveLength(2);
});

test('按类型导入整批校验，翻页清除勾选，末页删除后回到有效页', async ({ page }, info) => {
  const code = 'dict_files_' + info.retry;
  await openDict(page);
  await createType(page, code);
  const modal = page.getByRole('dialog');
  const body = page.locator('tbody');
  await page.getByRole('button', { name: '导入 CSV' }).click();
  await selectCsv(
    page,
    code + ',首项,A1,1,ACTIVE,"第一行\n第二行"\n\ntenant_status,越界,B,1,ACTIVE,',
  );
  await expect(modal.getByRole('alert')).toContainText('第 5 行');
  await expect(modal.getByRole('alert')).toContainText('未写入');
  await selectCsv(
    page,
    Array.from({ length: 11 }, (_, n) =>
      [code, '测试' + n, 'A' + n, n, 'ACTIVE', ''].join(','),
    ).join('\n'),
  );
  await expect(modal.getByText(/新增 11/)).toBeVisible();
  await expect(modal.getByRole('button', { name: '开始导入' })).toHaveCount(0);
  await modal.getByRole('button', { name: '关闭', exact: true }).click();
  await expect(body.getByRole('row')).toHaveCount(10);
  await expect(page.getByRole('button', { name: '删除类型' })).toBeDisabled();
  await page.getByLabel('选择全部行').check();
  await expect(page.getByText('已选择 10 项')).toBeVisible();
  await page.getByRole('button', { name: '下一页' }).click();
  await expect(body.getByRole('row')).toHaveCount(1);
  await expect(page.getByRole('button', { name: '批量删除' })).toHaveCount(0);
  await body.getByRole('button', { name: '删除', exact: true }).click();
  await modal.getByRole('button', { name: '确认', exact: true }).click();
  await expect(body.getByRole('row')).toHaveCount(10);
  await page.getByLabel('选择全部行').check();
  await page.getByRole('button', { name: '批量删除' }).click();
  await modal.getByLabel('确认类型编码').fill('wrong');
  await expect(modal.getByRole('button', { name: '确认删除', exact: true })).toBeDisabled();
  await modal.getByLabel('确认类型编码').fill(code);
  await modal.getByRole('button', { name: '确认删除', exact: true }).click();
  await expect(modal).toBeHidden();
  await expect(page.getByRole('button', { name: '删除类型' })).toBeEnabled();
  await page.getByRole('button', { name: '删除类型' }).click();
  await modal.getByRole('button', { name: '确认', exact: true }).click();
  await expect(page.getByRole('heading', { name: code })).toHaveCount(0);
});

test('新建停用项保留状态，双窗口编辑和删除都拒绝旧版本', async ({ page, context }, info) => {
  const code = 'dict_windows_' + info.retry;
  await openDict(page);
  await createType(page, code);
  const modal = page.getByRole('dialog');
  await page.getByRole('button', { name: '新建字典项' }).click();
  await modal.getByLabel('标签', { exact: true }).fill('初始配送');
  await modal.getByLabel('值', { exact: true }).fill('QA_VALUE');
  await modal.getByRole('combobox').click();
  await page.getByRole('option', { name: '停用', exact: true }).click();
  await modal.getByRole('button', { name: '保存', exact: true }).click();
  const row = page.getByRole('row').filter({ hasText: 'QA_VALUE' });
  await expect(row.locator('[data-column=status]')).toHaveText('停用');
  const other = await context.newPage();
  try {
    await other.goto('/system/dict');
    await other.getByRole('button', { name: new RegExp(code) }).click();
    const change = async (text: string) => {
      const record = other.getByRole('row').filter({ hasText: 'QA_VALUE' });
      await record.getByRole('button', { name: '编辑', exact: true }).click();
      const form = other.getByRole('dialog');
      await form.getByLabel('标签', { exact: true }).fill(text);
      await form.getByRole('button', { name: '保存', exact: true }).click();
      await expect(record).toContainText(text);
    };
    await row.getByRole('button', { name: '编辑', exact: true }).click();
    await modal.getByLabel('标签', { exact: true }).fill('待核对');
    await change('普通配送');
    await modal.getByRole('button', { name: '保存', exact: true }).click();
    await expect(modal.getByRole('alert')).toContainText('已被其他操作修改');
    await modal.getByRole('button', { name: '关闭并刷新' }).click();
    await expect(row).toContainText('普通配送');
    await row.getByRole('button', { name: '删除', exact: true }).click();
    await change('加急配送');
    await modal.getByRole('button', { name: '确认', exact: true }).click();
    await expect(modal.getByRole('alert')).toContainText('已被其他操作修改');
    await modal.getByRole('button', { name: '关闭并刷新' }).click();
    await expect(row).toContainText('加急配送');
  } finally {
    await other.close();
  }
  await row.getByRole('button', { name: '删除', exact: true }).click();
  await modal.getByRole('button', { name: '确认', exact: true }).click();
  await expect(row).toHaveCount(0);
  await page.getByRole('button', { name: '删除类型' }).click();
  await modal.getByRole('button', { name: '确认', exact: true }).click();
  await expect(page.getByRole('heading', { name: code })).toHaveCount(0);
});
