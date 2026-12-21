// lucidx-codegen:v1 system:asset
import { describe, expect, it, vi } from 'vitest';
import { getAsset, getAssetPage, updateAsset } from '@/api/asset';
import { http } from '@/api/http';
import type { Asset } from '@/types/asset';
import { draft, validate } from './form';

vi.mock('@/api/http', () => ({
  http: { get: vi.fn(), put: vi.fn() },
}));

describe('资产管理', () => {
  it('编辑时只复制公开字段，主键保持字符串', async () => {
    const row: Asset = {
      id: '9223372036854775807',
      code: 'A',
      name: 'A',
      quantity: 1,
      enabled: true,
      email: '***',
    };

    const body = draft(row);
    await updateAsset(row.id, body);

    expect(validate(body)).toBe('');
    expect(body).not.toHaveProperty('id');
    expect(body).not.toHaveProperty('email');
    expect(http.put).toHaveBeenCalledWith('/system/asset/9223372036854775807', body);
  });

  it('拒绝空白编号和路径穿越，筛选只转发允许的参数', async () => {
    expect(validate(draft())).not.toBe('');
    expect(() => getAsset('../admin')).toThrow();

    await getAssetPage({ pageNum: 2, pageSize: 10, filters: { code: 'A', tenantId: '3' } });

    expect(http.get).toHaveBeenCalledWith('/system/asset/page', {
      params: { pageNum: 2, pageSize: 10, code: 'A' },
    });
  });
});
