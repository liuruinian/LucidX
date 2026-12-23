import { beforeEach, describe, expect, it, vi } from 'vitest';
import { http } from './http';
import { exportDictCsv, getDictPage } from './dict';

vi.mock('./http', () => ({ http: { get: vi.fn() } }));

describe('字典项的读取范围', () => {
  beforeEach(() => vi.resetAllMocks());

  it('查询、翻页、排序都保留类型和已提交条件，忽略编辑中的无关字段', async () => {
    vi.mocked(http.get).mockResolvedValue({ records: [], total: '0' });
    await getDictPage({
      pageNum: 2,
      pageSize: 20,
      orderBy: 'sortNo',
      orderDirection: 'DESC',
      filters: { typeCode: 'order_status', keyword: '  A&B_50%  ', status: 'DISABLED', id: '1' },
    });
    expect(http.get).toHaveBeenCalledWith('/system/dict/page', {
      params: {
        typeCode: 'order_status',
        pageNum: 2,
        pageSize: 20,
        orderBy: 'sort_no',
        orderDirection: 'DESC',
        keyword: 'A&B_50%',
        status: 'DISABLED',
      },
    });
  });

  it('拒绝将其他类型的响应或精度丢失的行展示为当前字典项', async () => {
    for (const item of [
      { id: '47', typeCode: 'other' },
      { id: 91, typeCode: 'order_status' },
    ]) {
      vi.mocked(http.get).mockResolvedValueOnce({ records: [item], total: '1' });
      await expect(
        getDictPage({
          pageNum: 1,
          pageSize: 10,
          typeCode: 'order_status',
          filters: {},
        }),
      ).rejects.toThrow();
    }
  });

  it('导出只传当前的勾选主键，保留长整型精度，空勾选不能扩大范围', async () => {
    const csv = new Blob(['typeCode,label,value,sortNo,status,remark'], { type: 'text/csv' });
    vi.mocked(http.get).mockResolvedValue(csv);
    await exportDictCsv({ typeCode: 'order_status', ids: ['9007199254740993', '91'] });
    expect(http.get).toHaveBeenCalledWith('/system/dict/export', {
      params: { typeCode: 'order_status', ids: '9007199254740993,91' },
      responseType: 'blob',
    });
    await expect(exportDictCsv({ typeCode: 'order_status', ids: [] })).rejects.toThrow();
    expect(http.get).toHaveBeenCalledTimes(1);
  });

  it('下载异常的 HTML 或空文件时不报告导出成功', async () => {
    for (const blob of [
      new Blob(['login'], { type: 'text/html' }),
      new Blob([], { type: 'text/csv' }),
    ]) {
      vi.mocked(http.get).mockResolvedValueOnce(blob);
      await expect(exportDictCsv({ typeCode: 'order_status' })).rejects.toThrow();
    }
  });
});
