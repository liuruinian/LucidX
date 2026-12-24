import { expect, test, type Page } from '@playwright/test';

async function fixture(page: Page) {
  const errors: string[] = [];
  let unread = 2;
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
          permissions: ['system:notification:list', 'system:notification:read'],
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
              id: '1400',
              parentId: '1000',
              resourceType: 'MENU',
              resourceCode: 'system:notification:list',
              resourceName: '消息中心',
              routePath: '/system/notification',
              component: 'system/notification/index',
              visible: true,
              perms: 'system:notification:list',
            },
          ],
        },
      ]);
    }
    if (path === '/bff/api/system/notification/page') {
      return respond({
        records: [
          {
            id: '1',
            subject: '安全提醒',
            body: '请检查登录设备',
            notificationType: 'SECURITY',
            createdAt: '2026-12-24T10:00:00Z',
            readAt: null,
          },
        ],
        total: '1',
        pageNum: 1,
        pageSize: 10,
      });
    }
    if (path === '/bff/api/system/notification/summary') {
      return respond({
        unreadCount: unread,
        availableTypes: ['SECURITY', 'SYSTEM'],
        channelStatuses: [
          { channel: 'IN_APP', ready: 1, sending: 0, delivered: 4, dead: 0, lastDeliveredAt: null },
          { channel: 'SMTP', ready: 0, sending: 1, delivered: 2, dead: 1, lastDeliveredAt: null },
          {
            channel: 'WEBHOOK',
            ready: 0,
            sending: 0,
            delivered: 0,
            dead: 0,
            lastDeliveredAt: null,
          },
        ],
      });
    }
    if (path === '/bff/api/system/notification/read-all' && route.request().method() === 'PUT') {
      unread = 0;
      return respond(0);
    }
    if (path === '/bff/api/system/notification/preferences' && route.request().method() === 'GET') {
      return respond([
        { channel: 'IN_APP', notificationType: 'SECURITY', enabled: true },
        { channel: 'SMTP', notificationType: 'SECURITY', enabled: false },
      ]);
    }
    if (path === '/bff/api/system/notification/preferences' && route.request().method() === 'PUT') {
      return respond(null);
    }
    return respond(null);
  });
  await page.goto('/system/notification');
  await expect(page.getByRole('heading', { name: '消息中心', exact: true })).toBeVisible();
  return errors;
}

test.use({ viewport: { width: 390, height: 844 } });

test('消息中心在移动端完成批量已读与可访问偏好设置', async ({ page }) => {
  const errors = await fixture(page);
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(
    true,
  );
  await expect(page.getByLabel('未读消息数')).toContainText('2');
  await expect(page.getByLabel('通知渠道状态')).toContainText('死信 1');

  await page.getByRole('button', { name: '全部标为已读', exact: true }).click();
  await expect(page.getByLabel('未读消息数')).toContainText('0');

  await page.getByRole('button', { name: '通知偏好', exact: true }).click();
  const dialog = page.getByRole('dialog', { name: '通知偏好' });
  await expect(dialog).toBeVisible();
  const inboxSwitch = dialog.getByRole('switch', { name: '站内信 · SECURITY 通知' });
  await inboxSwitch.focus();
  await page.keyboard.press('Space');
  await dialog.getByRole('button', { name: '保存', exact: true }).click();
  await expect(dialog).toHaveCount(0);
  expect(errors).toEqual([]);
});
