import { expect, test, type Page } from '@playwright/test';

async function fixture(page: Page) {
  const errors: string[] = [];
  page.on('pageerror', (error) => errors.push(error.message));
  await page.route('**/bff/**', async (route) => {
    const path = new URL(route.request().url()).pathname;
    const respond = (data: unknown) => route.fulfill({ json: { code: 0, msg: '成功', data } });
    if (path === '/bff/auth/session') {
      return respond({
        profile: {
          userId: '91',
          username: 'fixture',
          tenantId: '2',
          tenantCode: 'fixture',
          isolation: 'ROW',
          roles: ['TENANT_ADMIN'],
          sessionVersion: 0,
          permissions: ['system:user:list'],
        },
        csrfToken: 'fixture-csrf',
        expiresIn: 3600,
      });
    }
    if (path === '/bff/api/system/menu/nav') {
      return respond([
        {
          id: '1000',
          resourceType: 'DIR',
          resourceCode: 'system',
          resourceName: '系统管理',
          visible: true,
          children: [
            {
              id: '1200',
              parentId: '1000',
              resourceType: 'MENU',
              resourceCode: 'system:user:list',
              resourceName: '用户管理',
              routePath: '/system/user',
              component: 'system/user/index',
              visible: true,
              perms: 'system:user:list',
            },
          ],
        },
      ]);
    }
    if (path === '/bff/api/system/user/page') {
      return respond({ records: [], total: '0', pageNum: 1, pageSize: 10 });
    }
    return respond(null);
  });
  await page.goto('/system/user');
  await expect(page.getByRole('heading', { name: '用户管理', exact: true })).toBeVisible();
  return errors;
}

test.use({ viewport: { width: 390, height: 844 } });

test('移动导航支持键盘焦点陷阱、Escape 恢复和辅助技术语义', async ({ page }) => {
  const errors = await fixture(page);
  const opener = page.getByRole('button', { name: '打开导航' });
  const sidebar = page.locator('.basic-layout__sidebar');

  await expect(sidebar).toHaveAttribute('inert', '');
  await expect(sidebar).toHaveAttribute('aria-hidden', 'true');
  await opener.focus();
  await opener.click();

  const dialog = page.getByRole('dialog', { name: '导航菜单' });
  const close = dialog.getByRole('button', { name: '关闭导航' });
  await expect(dialog).toBeVisible();
  await expect(close).toBeFocused();
  await expect(page.locator('.basic-layout__body')).toHaveAttribute('inert', '');
  expect(await page.evaluate(() => document.body.style.overflow)).toBe('hidden');

  await page.keyboard.press('Shift+Tab');
  await expect(dialog.getByRole('button', { name: '退出登录' })).toBeFocused();
  await page.keyboard.press('Tab');
  await expect(close).toBeFocused();

  await page.keyboard.press('Escape');
  await expect(dialog).toHaveCount(0);
  await expect(opener).toBeFocused();
  await expect(sidebar).toHaveAttribute('inert', '');
  await expect(sidebar).toHaveAttribute('aria-hidden', 'true');
  expect(await page.evaluate(() => document.body.style.overflow)).toBe('');
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(
    true,
  );
  expect(errors).toEqual([]);
});
