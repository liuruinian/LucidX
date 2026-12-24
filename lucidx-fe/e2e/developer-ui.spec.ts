import { expect, test, type Page } from '@playwright/test';

async function fixture(page: Page) {
  const errors: string[] = [];
  page.on('pageerror', (error) => errors.push(error.message));
  await page.route('**/openapi/developer/**', async (route) => {
    const request = route.request();
    const path = new URL(request.url()).pathname;
    expect(request.headers().authorization).toMatch(/^Signature keyId="ak_demo"/);
    expect(request.headers()['x-lx-date']).toBeTruthy();
    const respond = (data: unknown) => route.fulfill({ json: { code: 0, msg: '成功', data } });
    if (path === '/openapi/developer/profile') {
      return respond({
        tenantId: '2',
        tenantCode: 'tenant-a',
        appKey: 'ak_demo',
        customerCode: 'C001',
        customerName: 'Demo Customer',
        userId: '91',
        username: 'alice',
        nickname: 'Alice',
        status: 1,
        syncStatus: 'SYNCED',
      });
    }
    if (path === '/openapi/developer/routes') {
      return respond([
        {
          routeKey: 'demo_items',
          routeName: 'Demo Items',
          module: 'demo',
          httpMethod: 'GET',
          uri: '/demo/items',
          aclEnabled: true,
          status: 'ACTIVE',
          syncStatus: 'SYNCED',
        },
      ]);
    }
    if (path === '/openapi/developer/verify') {
      return respond({
        routeKey: 'demo_items',
        status: 200,
        elapsedMs: 12,
        headers: { 'content-type': ['application/json'] },
        body: '{"ok":true}',
        curl: 'curl -i -X GET "https://api.example.com/demo/items"',
      });
    }
    return route.fulfill({ status: 404, json: { code: 404, msg: 'not found' } });
  });
  await page.goto('/developer');
  await expect(
    page.getByRole('heading', { name: 'OpenAPI 开发者门户', exact: true }),
  ).toBeVisible();
  return errors;
}

test.use({ viewport: { width: 390, height: 844 } });

test('开发者门户在移动端使用 API Key 连接、聚焦身份并验证路由', async ({ page }) => {
  const errors = await fixture(page);
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(
    true,
  );

  await page.getByLabel('AppKey', { exact: true }).fill('ak_demo');
  await page.getByLabel('Secret', { exact: true }).fill('sk_demo');
  await page.getByRole('button', { name: '连接 API Key', exact: true }).click();

  await expect(page.getByRole('heading', { name: 'Demo Customer', exact: true })).toBeVisible();
  await expect(page.getByRole('heading', { name: 'Demo Customer', exact: true })).toBeFocused();
  await expect(page.getByText('/demo/items', { exact: true })).toBeVisible();
  expect(await page.evaluate(() => localStorage.getItem('ak_demo'))).toBeNull();

  await page.getByRole('button', { name: '验证调用', exact: true }).click();
  await expect(page.getByRole('status')).toContainText('HTTP 200');
  await expect(page.locator('.verification')).toContainText('curl -i -X GET');
  expect(errors).toEqual([]);
});
