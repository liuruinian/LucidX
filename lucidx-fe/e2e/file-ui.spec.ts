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
          permissions: ['system:file:*'],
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
              id: '1300',
              parentId: '1000',
              resourceType: 'MENU',
              resourceCode: 'system:file:list',
              resourceName: '文件管理',
              routePath: '/system/file',
              component: 'system/file/index',
              visible: true,
              perms: 'system:file:list',
            },
          ],
        },
      ]);
    }
    if (path === '/bff/api/system/file/page') {
      return respond({
        records: [
          {
            id: '42',
            fileName: 'sample.txt',
            mediaType: 'text/plain',
            byteSize: 24,
            sha256: 'a'.repeat(64),
          },
        ],
        total: '1',
        pageNum: 1,
        pageSize: 10,
      });
    }
    if (path === '/bff/api/system/file/42/preview') {
      return route.fulfill({
        status: 200,
        contentType: 'text/plain',
        headers: {
          'Cache-Control': 'no-store',
          'X-Content-Type-Options': 'nosniff',
          'Content-Security-Policy':
            "default-src 'none'; style-src 'unsafe-inline'; img-src data:; sandbox",
        },
        body: '<script>alert(1)</script>',
      });
    }
    return respond(null);
  });
  await page.goto('/system/file');
  await expect(page.getByRole('heading', { name: '文件管理', exact: true })).toBeVisible();
  return errors;
}

test.use({ viewport: { width: 390, height: 844 } });

test('文件页在 390px 无页面级横向溢出，预览弹窗管理焦点并纯文本渲染', async ({ page }) => {
  const errors = await fixture(page);
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(
    true,
  );

  const preview = page.getByRole('button', { name: '预览', exact: true });
  await preview.focus();
  await page.keyboard.press('Enter');

  const dialog = page.getByRole('dialog', { name: '文件预览' });
  await expect(dialog).toBeVisible();
  await expect(dialog).toContainText('<script>alert(1)</script>');
  await expect(dialog.locator('script')).toHaveCount(0);
  await expect(dialog.getByRole('button', { name: '关闭窗口', exact: true })).toBeFocused();

  await page.keyboard.press('Escape');
  await expect(dialog).toHaveCount(0);
  await expect(preview).toBeFocused();
  expect(errors).toEqual([]);
});
