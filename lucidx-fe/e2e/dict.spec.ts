import { expect, test } from '@playwright/test';
import { adminCredentials, login, sidebar } from './helpers';

test('字典类型、字典项、批量启停与导入导出全链路', async ({ page }) => {
  const suffix = `${Date.now()}`.slice(-8);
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
