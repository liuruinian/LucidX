import { beforeEach, describe, expect, it, vi } from 'vitest';
import { http } from './http';
import { getAssetPage } from './asset';

vi.mock('./http', () => ({ http: { get: vi.fn() } }));

describe('资产管理接口', () => {
  beforeEach(() => vi.resetAllMocks());

  it(' sends pagination, sorting and the applied code filter', async () => {
    vi.mocked(http.get).mockResolvedValue({ records: [], total: '0' });
    await getAssetPage({
      pageNum: 2,
      pageSize: 20,
      orderBy: 'code',
      orderDirection: 'ASC',
      filters: { code: 'A-1' },
    });

    expect(http.get).toHaveBeenCalledWith('/system/asset/page', {
      params: {
        pageNum: 2,
        pageSize: 20,
        orderBy: 'code',
        orderDirection: 'ASC',
        code: 'A-1',
      },
    });
  });
});
