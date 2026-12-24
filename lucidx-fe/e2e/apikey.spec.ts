import { createHmac } from 'node:crypto';
import { expect, type APIRequestContext, test } from '@playwright/test';
import { adminCredentials, login, sidebar } from './helpers';

function signedHeaders(appKey: string, secret: string, method: string, path: string) {
  const date = new Date().toUTCString();
  const signingString = `${appKey}\n${method} ${path}\ndate: ${date}\n`;
  const signature = createHmac('sha256', secret).update(signingString).digest('base64');
  return {
    Date: date,
    Authorization:
      `Signature keyId="${appKey}",algorithm="hmac-sha256",` +
      `headers="@request-target date",signature="${signature}"`,
  };
}

async function callGateway(
  request: APIRequestContext,
  appKey: string,
  secret: string,
  path: string,
) {
  return request.get(`http://localhost:9080${path}`, {
    headers: signedHeaders(appKey, secret, 'GET', path),
    failOnStatusCode: false,
  });
}

test('API-Key 全链路：建路由、同步 ACL、绑定授权、签名访问、轮换、禁用与清理', async ({
  page,
  request,
}) => {
  const suffix = `${Date.now()}`.slice(-8);
  const routeKey = `e2e_ping_${suffix}`;
  const routeName = `E2E演示接口${suffix}`;
  const routePath = `/e2e/ping/${suffix}`;
  const customerCode = `e2e_${suffix}`;
  const customerName = `E2E客户${suffix}`;

  await login(page, adminCredentials());
  await sidebar(page).getByRole('link', { name: 'API Key' }).click();
  await expect(page.getByRole('heading', { name: 'API Key' })).toBeVisible();

  // 1. 新建 OpenAPI 路由并同步到 APISIX（启用 ACL）
  await page.getByRole('tab', { name: /API 路由/ }).click();
  await page.getByRole('button', { name: '新建 API 路由', exact: true }).click();
  let dialog = page.getByRole('dialog');
  await dialog.getByPlaceholder('如 user_page').fill(routeKey);
  await dialog.getByPlaceholder('如 用户分页查询').fill(routeName);
  await dialog.getByPlaceholder('如 system / order').fill('e2e');
  await dialog.getByPlaceholder('/system/user/page').fill(routePath);
  await dialog.getByPlaceholder('节点 1 host').fill('demo-app.apisix.svc.cluster.local');
  await dialog.getByPlaceholder('端口').fill('5678');
  await dialog.getByRole('button', { name: '保存路由', exact: true }).click();
  await expect(dialog).toBeHidden();

  const routeRow = page.getByRole('row').filter({ hasText: routeKey });
  await expect(routeRow).toBeVisible();

  await page.getByRole('button', { name: '同步 API 路由', exact: true }).click();
  dialog = page.getByRole('dialog');
  await dialog.locator('.ak-check--required input').check();
  await dialog.getByRole('button', { name: '开始同步', exact: true }).click();
  await expect(dialog.getByText('全部路由同步成功')).toBeVisible();
  await dialog.getByRole('button', { name: '关闭', exact: true }).click();
  await expect(routeRow.getByText('已同步', { exact: true })).toBeVisible();

  // 2. 新建 API Key，Secret 仅展示一次
  await page.getByRole('tab', { name: /密钥列表/ }).click();
  await page.getByRole('button', { name: '新建 API Key', exact: true }).click();
  dialog = page.getByRole('dialog');
  await dialog.getByPlaceholder('如 1020008142530022').fill(customerCode);
  await dialog.getByPlaceholder('客户或企业名称').fill(customerName);
  await dialog.getByPlaceholder('联系人姓名').fill('E2E');
  await dialog.getByRole('button', { name: '创建并同步凭证', exact: true }).click();

  dialog = page.getByRole('dialog');
  await expect(dialog).toContainText('凭证 Secret（仅展示一次）');
  const secretCodes = dialog.locator('.ak-secret__row code');
  const appKey = (await secretCodes.nth(0).textContent())?.trim() ?? '';
  let secret = (await secretCodes.nth(1).textContent())?.trim() ?? '';
  expect(appKey).toMatch(/^ak_/);
  expect(secret).toMatch(/^sk_/);
  await dialog.getByRole('button', { name: '我已保存 Secret', exact: true }).click();
  await expect(dialog).toBeHidden();

  const keyRow = page.getByRole('row').filter({ hasText: customerName });
  await expect(keyRow).toBeVisible();

  // 3. 绑定同租户用户（未授权前仍应被 ACL 拒绝）
  await keyRow.getByRole('button', { name: /更多/ }).click();
  const moreMenu = page.getByRole('menu');
  await expect(moreMenu).toBeVisible();
  expect(await moreMenu.evaluate((element) => getComputedStyle(element).position)).toBe('fixed');
  const menuBounds = await moreMenu.boundingBox();
  expect((menuBounds?.x ?? -1) + (menuBounds?.width ?? 0)).toBeLessThanOrEqual(
    await page.evaluate(() => innerWidth),
  );
  expect((menuBounds?.y ?? -1) + (menuBounds?.height ?? 0)).toBeLessThanOrEqual(
    await page.evaluate(() => innerHeight),
  );
  await keyRow.getByRole('menuitem', { name: '绑定用户', exact: true }).click();
  dialog = page.getByRole('dialog');
  await dialog.getByRole('combobox', { name: '绑定用户' }).click();
  await page.getByRole('option', { name: '平台管理员（admin）', exact: true }).click();
  await dialog.getByRole('button', { name: '确认绑定', exact: true }).click();
  await expect(dialog).toBeHidden();
  await expect(keyRow).toContainText('admin');

  await expect
    .poll(async () => (await callGateway(request, appKey, secret, routePath)).status(), {
      timeout: 8000,
    })
    .toBe(403);

  // 4. API 授权后签名访问返回 200
  await keyRow.getByRole('button', { name: 'API 授权', exact: true }).click();
  dialog = page.getByRole('dialog');
  await expect(dialog.getByText(routeName)).toBeVisible();
  await dialog.locator('.auth-route').filter({ hasText: routeName }).click();
  await dialog.getByRole('button', { name: '保存授权', exact: true }).click();
  await expect(dialog).toBeHidden();

  await expect
    .poll(async () => (await callGateway(request, appKey, secret, routePath)).status(), {
      timeout: 8000,
    })
    .toBe(200);
  const okBody = await (await callGateway(request, appKey, secret, routePath)).text();
  expect(okBody).toContain('hello from apisix demo backend');

  // 5. 更新副本：旧 Secret 立即失效，新 Secret 可用
  const oldSecret = secret;
  await keyRow.getByRole('button', { name: /更多/ }).click();
  await keyRow.getByRole('menuitem', { name: '更新副本', exact: true }).click();
  dialog = page.getByRole('dialog');
  await dialog.getByRole('button', { name: '确认', exact: true }).click();

  dialog = page.getByRole('dialog');
  await expect(dialog).toContainText('凭证 Secret（仅展示一次）');
  secret = (await dialog.locator('.ak-secret__row code').nth(1).textContent())?.trim() ?? '';
  expect(secret).not.toBe(oldSecret);
  await dialog.getByRole('button', { name: '我已保存 Secret', exact: true }).click();
  await expect(dialog).toBeHidden();

  await expect
    .poll(async () => (await callGateway(request, appKey, oldSecret, routePath)).status(), {
      timeout: 8000,
    })
    .toBe(401);
  await expect
    .poll(async () => (await callGateway(request, appKey, secret, routePath)).status(), {
      timeout: 8000,
    })
    .toBe(200);

  // 6. 禁用 -> 403；重新启用 -> 200
  await keyRow.getByRole('button', { name: /更多/ }).click();
  await keyRow.getByRole('menuitem', { name: '禁用', exact: true }).click();
  dialog = page.getByRole('dialog');
  await dialog.getByRole('button', { name: '确认', exact: true }).click();
  await expect(dialog).toBeHidden();
  await expect
    .poll(async () => (await callGateway(request, appKey, secret, routePath)).status(), {
      timeout: 8000,
    })
    .toBe(403);

  await keyRow.getByRole('button', { name: /更多/ }).click();
  await keyRow.getByRole('menuitem', { name: '启用', exact: true }).click();
  dialog = page.getByRole('dialog');
  await dialog.getByRole('button', { name: '确认', exact: true }).click();
  await expect(dialog).toBeHidden();
  await expect
    .poll(async () => (await callGateway(request, appKey, secret, routePath)).status(), {
      timeout: 8000,
    })
    .toBe(200);

  // 7. 删除 API Key：清理 APISIX Consumer/凭证
  await keyRow.getByRole('button', { name: /更多/ }).click();
  await keyRow.getByRole('menuitem', { name: '删除', exact: true }).click();
  dialog = page.getByRole('dialog');
  await dialog.getByRole('button', { name: '确认', exact: true }).click();
  await expect(dialog).toBeHidden();
  await expect(keyRow).toHaveCount(0);
  await expect
    .poll(async () => (await callGateway(request, appKey, secret, routePath)).status(), {
      timeout: 8000,
    })
    .not.toBe(200);

  // 8. 删除路由并同步清理 APISIX managed 路由
  await page.getByRole('tab', { name: /API 路由/ }).click();
  const routeRowAfter = page.getByRole('row').filter({ hasText: routeKey });
  await routeRowAfter.getByRole('button', { name: '删除', exact: true }).click();
  dialog = page.getByRole('dialog');
  await dialog.getByRole('button', { name: '确认', exact: true }).click();
  await expect(dialog).toBeHidden();
  await expect(routeRowAfter).toHaveCount(0);

  await page.getByRole('button', { name: '同步 API 路由', exact: true }).click();
  dialog = page.getByRole('dialog');
  await dialog.getByText(/清理已下线路由/).click();
  await dialog.locator('.ak-check--required input').check();
  await dialog.getByRole('button', { name: '开始同步', exact: true }).click();
  await expect(dialog.getByText(/清理 1/)).toBeVisible();
  await dialog.getByRole('button', { name: '关闭', exact: true }).click();
});
