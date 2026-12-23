import { beforeEach, describe, expect, it, vi } from 'vitest';
import { http } from './http';
import { getTenantPage, changeTenantStatus, getTenant, deleteTenant } from './tenant';

vi.mock('./http', () => ({ http: { get: vi.fn(), put: vi.fn(), delete: vi.fn() } }));

describe('租户管理接口', () => {
  beforeEach(() => vi.resetAllMocks());
  it('只转发已应用的关键字和状态，分页参数保持不变', async () => {
    vi.mocked(http.get).mockResolvedValue({ records: [], total: '0', provisioningEnabled: false });
    const result = await getTenantPage({
      pageNum: 2,
      pageSize: 20,
      filters: { keyword: '  研发&A_1  ', status: 'DISABLED', validity: 'EXPIRED', tenantId: '3' },
    });
    expect(http.get).toHaveBeenCalledWith('/system/tenant/page', {
      params: {
        pageNum: 2,
        pageSize: 20,
        keyword: '研发&A_1',
        status: 'DISABLED',
        validity: 'EXPIRED',
      },
    });
    expect(result.provisioningEnabled).toBe(false);
  });
  it('支持工作台的普通分页请求且重置后不发送空白条件', async () => {
    await getTenantPage({ pageNum: 1, pageSize: 1, filters: { keyword: ' ', status: '' } });
    expect(http.get).toHaveBeenCalledWith('/system/tenant/page', {
      params: { pageNum: 1, pageSize: 1 },
    });
  });
  it('详情返回其他租户或非精确主键时阻止继续操作', async () => {
    for (const id of ['43', 42]) {
      vi.mocked(http.get).mockResolvedValueOnce({ id, tenantName: '示例', tenantCode: 'demo' });
      await expect(getTenant('42')).rejects.toThrow();
    }
  });
  it('启停和删除仅使用目标主键，提交详情返回的变更版本', async () => {
    const id = '9007199254740995';
    await changeTenantStatus(id, 'DISABLED', 'rev1');
    expect(http.put).toHaveBeenCalledWith('/system/tenant/' + id + '/status', {
      status: 'DISABLED',
      expectedRevision: 'rev1',
    });
    await deleteTenant(id, 'rev2');
    expect(http.delete).toHaveBeenCalledWith('/system/tenant/' + id, {
      params: { expectedRevision: 'rev2' },
    });
  });
});
