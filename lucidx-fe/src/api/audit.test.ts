import { describe, expect, it, vi } from 'vitest';
import { getAuditPage } from './audit';
import { http } from './http';

vi.mock('./http', () => ({ http: { get: vi.fn() } }));

describe('审计游标查询', () => {
  it('只向服务端发送游标、有效筛选条件和窗口大小', async () => {
    const page = { records: [], nextCursor: null };
    const cursor = '9c03b636-d4a9-44e5-aea7-7ad233058ee5';
    const tenantId = '260689603802062849';
    vi.mocked(http.get).mockResolvedValueOnce(page);

    const result = await getAuditPage({ cursor, tenantId, pageNum: 4, pageSize: 50 });

    expect(result).toBe(page);
    expect(http.get).toHaveBeenCalledWith('/system/audit/page', {
      params: { mode: 'cursor', cursor, tenantId, pageSize: 50 },
    });
  });
});
