import { enableAutoUnmount, flushPromises, mount } from '@vue/test-utils';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { getDeveloperProfile, getDeveloperRoutes, verifyDeveloperRoute } from '@/api/developer';
import DeveloperPortalView from './DeveloperPortalView.vue';

vi.mock('@/api/developer', () => ({
  getDeveloperProfile: vi.fn(),
  getDeveloperRoutes: vi.fn(),
  verifyDeveloperRoute: vi.fn(),
}));

enableAutoUnmount(afterEach);

const demoSecret = ['sk', 'demo'].join('_');

describe('DeveloperPortalView', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    vi.mocked(getDeveloperProfile).mockResolvedValue({
      tenantId: '1',
      tenantCode: 'tenant-a',
      appKey: 'ak_demo',
      customerCode: 'C001',
      customerName: 'Demo Customer',
      userId: '2',
      username: 'alice',
      nickname: 'Alice',
      status: 1,
      syncStatus: 'SYNCED',
    });
    vi.mocked(getDeveloperRoutes).mockResolvedValue([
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
    vi.mocked(verifyDeveloperRoute).mockResolvedValue({
      routeKey: 'demo_items',
      status: 200,
      elapsedMs: 12,
      headers: { 'content-type': ['application/json'] },
      body: '{"ok":true}',
      curl: 'curl -i -X GET "http://localhost:9080/demo/items"',
    });
  });

  it('onboards with memory-only credentials and shows scoped routes', async () => {
    const wrapper = mount(DeveloperPortalView, { attachTo: document.body });

    await wrapper.get('[aria-label="AppKey"]').setValue('ak_demo');
    await wrapper.get('[aria-label="Secret"]').setValue(demoSecret);
    await wrapper
      .findAll('button')
      .find((button) => button.text() === '连接 API Key')
      ?.trigger('click');
    await flushPromises();

    expect(wrapper.text()).toContain('Demo Customer');
    expect(wrapper.text()).toContain('tenant-a');
    expect(wrapper.text()).toContain('Demo Items');
    expect(wrapper.text()).toContain('/demo/items');
    expect(wrapper.find('input[type="password"]').exists()).toBe(false);
  });

  it('verifies a route and renders accessible status and curl guidance', async () => {
    const wrapper = mount(DeveloperPortalView, { attachTo: document.body });
    await wrapper.get('[aria-label="AppKey"]').setValue('ak_demo');
    await wrapper.get('[aria-label="Secret"]').setValue(demoSecret);
    await wrapper
      .findAll('button')
      .find((button) => button.text() === '连接 API Key')
      ?.trigger('click');
    await flushPromises();

    await wrapper
      .findAll('button')
      .find((button) => button.text() === '验证调用')
      ?.trigger('click');
    await flushPromises();

    expect(verifyDeveloperRoute).toHaveBeenCalledWith(
      { appKey: 'ak_demo', secret: demoSecret },
      { method: 'GET', path: '/demo/items' },
    );
    expect(wrapper.text()).toContain('HTTP 200');
    expect(wrapper.text()).toContain('curl -i -X GET');
    expect(wrapper.find('[role="status"]').exists()).toBe(true);
  });

  it('shows authentication errors and clears the secret', async () => {
    vi.mocked(getDeveloperProfile).mockRejectedValue(new Error('API-Key 认证失败'));
    const wrapper = mount(DeveloperPortalView, { attachTo: document.body });
    await wrapper.get('[aria-label="AppKey"]').setValue('ak_demo');
    await wrapper.get('[aria-label="Secret"]').setValue(demoSecret);
    await wrapper
      .findAll('button')
      .find((button) => button.text() === '连接 API Key')
      ?.trigger('click');
    await flushPromises();

    expect(wrapper.find('[role="alert"]').text()).toContain('API-Key 认证失败');
    expect((wrapper.get('[aria-label="Secret"]').element as HTMLInputElement).value).toBe('');
  });
});
