import { expect, test } from '@playwright/test';
import { adminCredentials, login, logout, sidebar } from './helpers';

test('登录后侧栏按权限渲染，硬刷新仍保持动态路由', async ({ page }) => {
  await login(page, adminCredentials());

  await expect(sidebar(page).getByRole('link', { name: '租户管理' })).toBeVisible();
  await expect(sidebar(page).getByRole('link', { name: '用户管理' })).toBeVisible();
  await expect(sidebar(page).getByRole('link', { name: '角色管理' })).toBeVisible();
  await expect(sidebar(page).getByRole('link', { name: '菜单管理' })).toBeVisible();
  await expect(sidebar(page).getByRole('link', { name: '产品包管理' })).toBeVisible();
  await expect(sidebar(page).getByRole('link', { name: '字典管理' })).toBeVisible();

  await page.reload();
  await expect(page).toHaveURL(/\/workspace$/);
  await expect(sidebar(page).getByRole('link', { name: '用户管理' })).toBeVisible();
});

test('浏览器只持有 HttpOnly 会话 Cookie，不持久化 OAuth2 Token', async ({ page, context }) => {
  await login(page, adminCredentials());

  const session = await page.request.get('/bff/auth/session');
  expect(session.ok()).toBeTruthy();
  const { data } = await session.json();
  expect(data.profile.sessionVersion).toMatch(/^\d+$/);
  expect(data.expiresIn).toMatch(/^\d+$/);
  expect(data.profile.tenantId).toMatch(/^\d+$/);
  expect(data.profile.userId).toMatch(/^\d+$/);

  const storage = await page.evaluate(() => ({
    local: { ...window.localStorage },
    session: { ...window.sessionStorage },
  }));
  expect(JSON.stringify(storage)).not.toMatch(
    /access_token|refresh_token|Bearer\s+[A-Za-z0-9_-]+\.[A-Za-z0-9_-]+\./,
  );

  const cookies = await context.cookies();
  const sessionCookie = cookies.find((cookie) => cookie.name === 'lx_session');
  expect(sessionCookie).toBeDefined();
  expect(sessionCookie?.httpOnly).toBe(true);
  expect(sessionCookie?.sameSite).toBe('Lax');
  expect(sessionCookie?.path).toBe('/');
});

test('业务写请求缺少 CSRF Token 时被 BFF 拒绝', async ({ page }) => {
  await login(page, adminCredentials());

  const response = await page.request.post('/bff/api/system/tenant/page', {
    data: { pageNum: 1, pageSize: 1 },
  });

  expect(response.status()).toBe(403);
  expect(await response.json()).toMatchObject({ code: 403 });
});

test('跨站 Origin 的登录请求被拒绝', async ({ page }) => {
  await page.goto('/login');
  const csrfResponse = await page.request.get('/bff/auth/csrf');
  expect(csrfResponse.status()).toBe(200);
  const csrf = (await csrfResponse.json()).data.csrfToken as string;

  const response = await page.request.post('/bff/auth/login', {
    data: {
      tenantCode: 'platform',
      username: 'admin',
      password: crypto.randomUUID(),
      rememberIdentity: false,
    },
    headers: {
      'X-CSRF-Token': csrf,
      Origin: 'https://evil.example',
    },
  });

  expect(response.status()).toBe(403);
});

test('登出后会话与业务接口立即失效', async ({ page }) => {
  await login(page, adminCredentials());
  await logout(page);

  const sessionResponse = await page.request.get('/bff/auth/session');
  expect(sessionResponse.status()).toBe(401);

  const businessResponse = await page.request.get(
    '/bff/api/system/tenant/page?pageNum=1&pageSize=1',
  );
  expect(businessResponse.status()).toBe(401);
  expect(businessResponse.headers()['x-lx-session-expired']).toBe('true');
});
