import { expect, test } from '@playwright/test';
import { login, logout, type Credentials, adminCredentials } from './helpers';

test.describe.configure({ mode: 'serial' });

function observerCredentials(password: string): Credentials {
  return { tenantCode: 'fixture', username: 'observer', password };
}

async function openAudit(page: Parameters<typeof login>[0], credentials: Credentials) {
  await login(page, credentials);
  await page.goto('/system/audit');
  await expect(page.getByRole('heading', { name: '审计记录', exact: true })).toBeVisible();
}

test('平台管理员可浏览导出，并在 390 像素详情视图中保持可用', async ({ page }) => {
  await openAudit(page, adminCredentials());
  const rows = page.locator('tbody tr:not(.lx-data-table__skeleton-row)');
  await expect(rows.first()).toBeVisible();
  await expect(page.getByRole('button', { name: '导出审计', exact: true })).toBeVisible();

  const exportResponse = page.waitForResponse(
    (response) =>
      response.url().includes('/bff/api/system/audit/export') &&
      response.request().method() === 'GET',
  );
  await page.getByRole('button', { name: '导出审计', exact: true }).click();
  await expect((await exportResponse).status()).toBe(200);

  await page.setViewportSize({ width: 390, height: 844 });
  await rows.first().getByRole('button', { name: '详情', exact: true }).click();
  const dialog = page.getByRole('dialog', { name: '审计详情' });
  await expect(dialog).toBeVisible();
  await expect(dialog.getByText('安全元数据', { exact: true })).toBeVisible();
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(
    true,
  );
  const bounds = await dialog.boundingBox();
  expect(bounds?.width ?? 999).toBeLessThanOrEqual(390);
});

test('真实服务游标过期时保留上一页并提示重新加载', async ({ page }) => {
  let first = true;
  await page.route('**/bff/api/system/audit/page**', async (route) => {
    if (first) {
      first = false;
      const response = await route.fetch();
      const payload = (await response.json()) as {
        code: number;
        msg: string;
        data: { records: unknown[]; nextCursor: string | null };
      };
      payload.data.nextCursor = payload.data.nextCursor ?? 'expired-cursor';
      await route.fulfill({ response, json: payload });
      return;
    }
    await route.fulfill({
      status: 409,
      contentType: 'application/json',
      body: JSON.stringify({ code: 1004, msg: '游标已过期，请重新加载', data: null }),
    });
  });

  await openAudit(page, adminCredentials());
  await expect(page.getByText('第 1 页', { exact: false })).toBeVisible();
  await page.getByRole('button', { name: '下一页', exact: true }).click();
  await expect(page.getByRole('alert')).toContainText('游标已过期');
  await expect(page.getByText('第 1 页', { exact: false })).toBeVisible();
});

test('仅有审计读取权限的用户看不到导出入口', async ({ page }) => {
  const credentials = adminCredentials();
  await openAudit(page, credentials);
  await logout(page);
  await openAudit(page, observerCredentials(credentials.password));
  await expect(page.getByRole('button', { name: '导出审计', exact: true })).toHaveCount(0);
});
