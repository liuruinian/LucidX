import { afterEach, describe, expect, it, vi } from 'vitest';
import { provisionTenant } from '@/api/saas';
import { useProvisionTenant } from './useProvisionTenant';

vi.mock('@/api/saas', () => ({ provisionTenant: vi.fn() }));

describe('首次开通', () => {
  afterEach(() => {
    vi.resetAllMocks();
  });

  it('keeps the idempotency key on retry, replaces it on change and clears a successful password', async () => {
    const submit = vi.mocked(provisionTenant);
    submit.mockRejectedValueOnce(new Error('连接中断'));
    submit.mockRejectedValueOnce(new Error('连接中断'));
    submit.mockResolvedValueOnce({
      tenantId: '1',
      packageId: '2',
      organizationId: '3',
      departmentId: '4',
      administratorId: '5',
      roleId: '6',
    });
    const { form, save, error } = useProvisionTenant();
    Object.assign(form, {
      tenantCode: 'acme',
      tenantName: '企业',
      packageId: '2',
      organizationName: '总部',
      username: 'manager',
      password: crypto.randomUUID(),
    });

    expect(await save()).toBeUndefined();
    expect(error.value).toContain('连接中断');
    await save();
    form.organizationName = '新总部';
    const created = await save();

    const keys = submit.mock.calls.map(([, key]) => key);
    expect(keys[0]).toMatch(/^[0-9a-f-]{36}$/);
    expect(keys[1]).toBe(keys[0]);
    expect(keys[2]).not.toBe(keys[0]);
    expect(created?.tenantId).toBe('1');
    expect(form.password).toBe('');
    expect(error.value).toBe('');
  });

  it('does not submit a missing package, invalid code or overlong UTF-8 password', async () => {
    const { form, save, error } = useProvisionTenant();
    Object.assign(form, {
      tenantCode: 'bad code',
      tenantName: '企业',
      organizationName: '总部',
      username: 'manager',
      password: String.fromCodePoint(0x4e00 + crypto.getRandomValues(new Uint8Array(1))[0]).repeat(
        25,
      ),
    });

    await save();
    expect(error.value).toContain('租户编码');
    form.tenantCode = 'acme';
    await save();
    expect(error.value).toContain('产品包');
    form.packageId = '1';
    await save();

    expect(error.value).toContain('72');
    expect(provisionTenant).not.toHaveBeenCalled();
  });
});
