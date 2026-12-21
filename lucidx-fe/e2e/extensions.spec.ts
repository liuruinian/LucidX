import { readFile } from 'node:fs/promises';

import { expect, test, type Page } from '@playwright/test';

import { adminCredentials, login, logout, sidebar } from './helpers';

async function enter(page: Page, name: string, username = 'admin') {
  const tenantCode = process.env.E2E_BUSINESS_TENANT_CODE;
  if (!tenantCode || process.env.LUCIDX_E2E !== '1') {
    throw new Error('仅可在隔离扩展环境中运行');
  }

  await login(page, { ...adminCredentials(), tenantCode, username });
  await sidebar(page).getByRole('link', { name, exact: true }).click();
  await expect(page.getByRole('heading', { name, exact: true })).toBeVisible();
}

async function choose(page: Page, name: string, option: RegExp) {
  await page.getByRole('combobox', { name, exact: true }).click();
  await page.getByRole('option', { name: option }).click();
}

async function file(page: Page, action: string) {
  const result = page.waitForEvent('download');
  await page.getByRole('button', { name: action, exact: true }).click();
  const download = await result;
  expect(await download.failure()).toBeNull();
  return readFile(await download.path());
}

test('发布 BPMN，申请人不能自批，独立审批员处理后可追踪结果', async ({ page }) => {
  await enter(page, '流程审批');
  await page.getByLabel('流程名称').fill('差旅申请');
  await page.getByLabel('节点 1 名称').fill('主管复核');
  await choose(page, '节点 1 审批人', /reviewer/);
  await page.getByRole('button', { name: '发布流程' }).click();
  await expect(page.getByText('差旅申请', { exact: true })).toBeVisible();
  const diagram = (await file(page, '下载 BPMN')).toString('utf8');
  expect(diagram).toContain('主管复核');
  expect(diagram).toContain('BPMNDiagram');

  await page.getByLabel('申请标题').fill('外地走访');
  await page.getByRole('button', { name: '发起申请' }).click();
  await expect(page.getByText('审批中', { exact: true })).toBeVisible();
  await expect(page.getByRole('button', { name: '通过', exact: true })).toHaveCount(0);
  await logout(page);

  await enter(page, '流程审批', 'reviewer');
  await expect(page.getByLabel('流程名称')).toHaveCount(0);
  await expect(sidebar(page).getByRole('link', { name: '经营报表' })).toHaveCount(0);
  const response = await page.request.get('/bff/api/system/report');
  expect(response.status()).toBe(403);
  await expect(page.getByText('外地走访')).toBeVisible();
  await page.getByRole('button', { name: '通过', exact: true }).click();
  await expect(page.getByText('暂无待办')).toBeVisible();
  await logout(page);

  await enter(page, '流程审批');
  await expect(page.getByText('已通过', { exact: true })).toBeVisible();
});

test('在线编排报表，预览仅显示掩码并导出三种真实文档', async ({ page }) => {
  await enter(page, '经营报表');
  const chinese = process.env.E2E_REPORT_CJK === '1';
  const labels = ['Ref', 'Date', 'Group', 'Amount', 'Contact'];
  await page.getByLabel('报表标题').fill(chinese ? '费用明细' : 'Expenses');
  await page.getByLabel('包含邮箱').check();
  if (!chinese) {
    for (const [i, label] of labels.entries()) {
      await page.getByLabel(`第 ${i + 1} 列标题`).fill(label);
    }
  }
  await page.getByRole('button', { name: '第 5 列上移' }).click();
  await page.getByRole('button', { name: '保存报表' }).click();
  await expect(page.getByText(chinese ? '费用明细' : 'Expenses', { exact: true })).toBeVisible();

  await page.getByLabel('台账单号').fill('LX-4221');
  await page.getByLabel('入账日期', { exact: true }).fill('2026-02-20');
  await page.getByLabel('明细分类').fill(chinese ? '销售' : 'Sales');
  await page.getByLabel('明细金额').fill('1200.50');
  await page.getByLabel('联系邮箱').fill('office@example.org');
  await page.getByRole('button', { name: '登记明细' }).click();
  await expect(page.getByLabel('台账单号')).toHaveValue('');
  await page.getByRole('button', { name: '预览报表' }).click();
  const table = page.getByRole('table', { name: '报表预览' });
  await expect(table).toContainText('LX-4221');
  await expect(table).toContainText('*');
  await expect(table).not.toContainText('office@');
  await expect(table.getByRole('columnheader').nth(3)).toHaveText(chinese ? '邮箱' : 'Contact');
  for (const format of ['XLSX', 'DOCX', 'PDF']) {
    const bytes = await file(page, `导出 ${format}`);
    const magic = format === 'PDF' ? '%PDF' : 'PK';
    expect(bytes.subarray(0, magic.length).toString()).toBe(magic);
  }

  await page.getByLabel('起始日期').fill('2026-03-01');
  await page.getByRole('button', { name: '预览报表' }).click();
  await expect(page.getByText('当前范围无明细')).toBeVisible();
});

test('所见节点可编辑，试算、DSL 和发布后的执行路径一致', async ({ page }) => {
  await enter(page, '规则编排');
  await page.getByLabel('规则名称').fill('费用复核');
  await page.getByLabel('start 阈值').fill('750.25');
  await page.getByLabel('试算金额').fill('750.25');
  await page.getByRole('button', { name: '试算草稿' }).click();
  await expect(page.getByRole('status', { name: '执行结果' })).toContainText('复核');
  await page.getByRole('button', { name: '编辑 DSL' }).click();
  const source = page.getByLabel('规则文本');
  const valid = await source.inputValue();
  expect(valid).toContain('amount >= 750.25');
  await source.fill('start RUN SQL');
  await page.getByRole('button', { name: '应用到节点' }).click();
  await expect(page.getByRole('alert')).toContainText('语法');
  await source.fill(valid);
  await page.getByRole('button', { name: '应用到节点' }).click();
  await page.getByRole('button', { name: '发布规则' }).click();
  await expect(page.getByText('费用复核', { exact: true })).toBeVisible();
  await page.getByLabel('试算金额').fill('750.24');
  await page.getByRole('button', { name: '执行已发布规则' }).click();
  await expect(page.getByRole('status', { name: '执行结果' })).toContainText('放行');
  await expect(page.getByRole('status', { name: '执行结果' })).toContainText('start → pass');
});

test('通过已同步的 API-Key 绑定授予和撤销只读状态查询', async ({ page }) => {
  await enter(page, '集成管理');
  await choose(page, 'API-Key 绑定', /测试接入方/);
  await page.getByLabel('接入标签').fill('企业助手');
  await page.getByRole('button', { name: '授予状态查询' }).click();
  await expect(page.getByText('企业助手', { exact: true })).toBeVisible();
  await page.getByRole('button', { name: '撤销授权' }).click();
  await page.getByRole('button', { name: '确认撤销' }).click();
  await expect(page.getByText('暂无接入授权')).toBeVisible();
});
