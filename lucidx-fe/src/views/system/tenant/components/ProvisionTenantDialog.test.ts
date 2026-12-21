import { flushPromises, mount } from '@vue/test-utils';
import { afterEach, describe, expect, it, vi } from 'vitest';

import { getPackageOptions } from '@/api/package';
import { provisionTenant } from '@/api/saas';
import ProvisionTenantDialog from './ProvisionTenantDialog.vue';

vi.mock('@/api/package', () => ({ getPackageOptions: vi.fn() }));
vi.mock('@/api/saas', () => ({ provisionTenant: vi.fn() }));

describe('开通租户弹窗', () => {
  afterEach(() => {
    vi.resetAllMocks();
  });

  it('keeps submission disabled when package lookup fails or no active package is available', async () => {
    vi.mocked(getPackageOptions)
      .mockRejectedValueOnce(new Error('无法读取产品包'))
      .mockResolvedValueOnce([]);
    const view = mount(ProvisionTenantDialog, {
      props: { open: true },
      global: {
        stubs: {
          LxDialog: { template: '<div><slot /><slot name="footer" /></div>' },
          LxSelect: true,
        },
      },
    });
    await flushPromises();

    expect(view.get('[role="alert"]').text()).toContain('无法读取产品包');
    const retry = view.findAll('button').find((item) => item.text() === '重新加载');
    await retry?.trigger('click');
    await flushPromises();

    expect(view.text()).toContain('暂无可用产品包');
    const save = view.findAll('button').find((item) => item.text() === '确认开通');
    expect(save?.attributes('disabled')).toBeDefined();
    expect(provisionTenant).not.toHaveBeenCalled();
    view.unmount();
  });
});
