import { beforeEach, describe, expect, it, vi } from 'vitest';
import { http } from './http';
import { assignRoleResources, getRoleGrantView, getRolePage, previewRoleResources } from './role';

vi.mock('./http', () => ({ http: { get: vi.fn(), post: vi.fn(), put: vi.fn() } }));

describe('role API', () => {
  beforeEach(() => vi.resetAllMocks());

  it('maps table filters to the GET query while preserving pagination', async () => {
    await getRolePage({
      pageNum: 3,
      pageSize: 20,
      filters: { keyword: '  OPS  ', status: 'DISABLED', ignored: 'x' },
    });
    expect(http.get).toHaveBeenCalledWith('/system/role/page', {
      params: {
        pageNum: 3,
        pageSize: 20,
        keyword: 'OPS',
        status: 'DISABLED',
      },
    });
  });

  it('does not treat a legacy response or the wrong role as an empty permission tree', async () => {
    vi.mocked(http.get).mockResolvedValueOnce({ id: '9', resourceIds: [] });
    await expect(getRoleGrantView('9')).rejects.toThrow();
    vi.mocked(http.get).mockResolvedValueOnce({
      roleId: '10',
      resourceIds: [],
      readOnly: false,
      selectableIds: [],
      tree: [],
    });
    await expect(getRoleGrantView('9')).rejects.toThrow();
    vi.mocked(http.get).mockResolvedValueOnce({
      roleId: '9',
      resourceIds: [42],
      readOnly: false,
      selectableIds: ['42'],
      tree: [],
    });
    await expect(getRoleGrantView('9')).rejects.toThrow();
    vi.mocked(http.get).mockResolvedValueOnce({
      roleId: '9',
      resourceIds: ['42'],
      readOnly: false,
      selectableIds: ['42'],
      tree: [],
    });
    await expect(getRoleGrantView('9')).rejects.toThrow();
  });

  it('sends the same explicit target and saved snapshot in preview and save, without rounding IDs', async () => {
    const roleId = '9223372036854775801';
    const selected = ['9223372036854775800'];
    const saved = ['1'];
    await previewRoleResources(roleId, selected, saved);
    await assignRoleResources(roleId, selected, saved);
    const expected = { targetResourceIds: ['9223372036854775800'], expectedResourceIds: ['1'] };
    expect(http.post).toHaveBeenCalledWith(
      '/system/role/9223372036854775801/resources/preview',
      expected,
    );
    expect(http.put).toHaveBeenCalledWith('/system/role/9223372036854775801/resources', expected);
  });
});
