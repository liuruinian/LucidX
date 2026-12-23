import { beforeEach, describe, expect, it, vi } from 'vitest';
import { http } from './http';
import { bindUserRoles, getUserPage, getUserRoleBindings } from './user';

vi.mock('./http', () => ({ http: { get: vi.fn(), put: vi.fn() } }));

describe('用户管理接口', () => {
  beforeEach(() => vi.resetAllMocks());
  it('只将已应用的筛选项送到列表查询，并保留分页和额度', async () => {
    const response = {
      records: [],
      total: '0',
      pageNum: 1,
      pageSize: 20,
      usedAccounts: '8',
      maxUsers: 10,
      readOnly: false,
    };
    vi.mocked(http.get).mockResolvedValue(response);
    const result = await getUserPage({
      pageNum: 1,
      pageSize: 20,
      filters: { keyword: '  alice  ', status: 'DISABLED', tenantId: '123' },
    });
    expect(http.get).toHaveBeenCalledWith('/system/user/page', {
      params: { pageNum: 1, pageSize: 20, keyword: 'alice', status: 'DISABLED' },
    });
    expect(result.usedAccounts).toBe('8');
  });
  it('拒绝缺少用户归属、其他用户或角色 ID 不精确的回显', async () => {
    for (const value of [
      { roleIds: [] },
      { userId: '91', readOnly: false, roles: [] },
      { userId: '90', readOnly: false, roles: [{ id: 12 }] },
    ]) {
      vi.mocked(http.get).mockResolvedValueOnce(value);
      await expect(getUserRoleBindings('90')).rejects.toThrow();
    }
  });
  it('提交完整角色目标与首次加载的集合，保留长整型 ID', async () => {
    await bindUserRoles('9223372036854775801', ['23'], ['9007199254740993']);
    expect(http.put).toHaveBeenCalledWith('/system/user/9223372036854775801/roles', {
      roleIds: ['23'],
      expectedRoleIds: ['9007199254740993'],
    });
  });
});
