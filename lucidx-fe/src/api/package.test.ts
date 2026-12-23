import { beforeEach, describe, expect, it, vi } from 'vitest';
import { http } from './http';
import { getPackagePage, getPackage, deletePackage } from './package';

vi.mock('./http', () => ({ http: { get: vi.fn(), post: vi.fn(), put: vi.fn(), delete: vi.fn() } }));
beforeEach(() => vi.resetAllMocks());
describe('产品包请求', () => {
  it('转发当前分页、已提交的筛选和绑定状态，排除无关参数', async () => {
    await getPackagePage({
      pageNum: 3,
      pageSize: 20,
      filters: { keyword: '  研发&合作_%  ', binding: 'BOUND', tenantId: '42' },
    });
    expect(http.get).toHaveBeenCalledWith('/system/package/page', {
      params: { pageNum: 3, pageSize: 20, keyword: '研发&合作_%', binding: 'BOUND' },
    });
  });
  it('重置时去掉空条件，仍兼容顶层关键字', async () => {
    await getPackagePage({ pageNum: 1, pageSize: 10, keyword: ' pro ', filters: {} });
    expect(http.get).toHaveBeenCalledWith('/system/package/page', {
      params: { pageNum: 1, pageSize: 10, keyword: 'pro' },
    });
    await getPackagePage({ pageNum: 1, pageSize: 10, filters: { keyword: ' ', binding: '' } });
    expect(http.get).toHaveBeenLastCalledWith('/system/package/page', {
      params: { pageNum: 1, pageSize: 10 },
    });
  });
  it('阻止错包、缺少版本、资源数量不一致和数值化长整型主键的回显', async () => {
    const value = {
      id: '32',
      revision: 'v1',
      packageCode: 'pro',
      packageName: '企业版',
      resourceIds: ['9007199254740995'],
      totalResourceCount: 1,
      tenantCount: '0',
      menuCount: 1,
      buttonCount: 0,
      apiCount: 0,
    };
    for (const response of [
      { ...value, id: '33' },
      { ...value, revision: undefined },
      { ...value, resourceIds: [] },
      { ...value, resourceIds: [9001] },
      { ...value, resourceIds: ['11', '11'], totalResourceCount: 2 },
    ]) {
      vi.mocked(http.get).mockResolvedValueOnce(response);
      await expect(getPackage('32')).rejects.toThrow();
    }
    vi.mocked(http.get).mockResolvedValueOnce(value);
    expect(await getPackage('32')).toEqual(value);
  });
  it('删除请求同时传递加载时的版本', async () => {
    await deletePackage('9007199254740995', 'v1');
    expect(http.delete).toHaveBeenCalledWith('/system/package/9007199254740995', {
      params: { expectedRevision: 'v1' },
    });
  });
});
