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
    document.body.innerHTML = '';
  });

  it('两次密码一致才允许开通，并把规范化的租户编码返回列表', async () => {
    vi.mocked(getPackageOptions).mockResolvedValue([
      { id: '9', packageCode: 'plan', packageName: '企业版' },
    ]);
    vi.mocked(provisionTenant).mockResolvedValue({
      tenantId: '10',
      packageId: '9',
      organizationId: '11',
      departmentId: '12',
      administratorId: '13',
      roleId: '14',
    });
    const view = mount(ProvisionTenantDialog, {
      props: { open: true },
      global: {
        stubs: {
          LxDialog: { template: '<div><slot/><slot name="footer"/></div>' },
          LxSelect: {
            template:
              '<button class="select" @click.prevent="$emit(\'update:modelValue\',\'9\')">企业版</button>',
          },
        },
      },
    });
    await flushPromises();
    const secret = crypto.randomUUID();
    for (const [name, value] of [
      ['租户编码', ' test_02 '],
      ['租户名称', '首开测试'],
      ['组织名称', '总部'],
      ['管理员账号', 'manager'],
      ['初始密码', secret],
      ['确认密码', secret + 'x'],
    ]) {
      await view.get('input[aria-label="' + name + '"]').setValue(value);
    }
    await view.get('.select').trigger('click');
    await view.get('form').trigger('submit');
    expect(provisionTenant).not.toHaveBeenCalled();
    expect(view.text()).toContain('不一致');
    await view.get('input[aria-label="确认密码"]').setValue(secret);
    await view.get('form').trigger('submit');
    await flushPromises();
    expect(provisionTenant).toHaveBeenCalledTimes(1);
    expect(view.emitted('saved')).toEqual([['test_02']]);
    for (const input of view.findAll('input[type=password]'))
      expect((input.element as HTMLInputElement).value).toBe('');
    view.unmount();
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
