import { describe, expect, it, vi } from 'vitest';
import type { LxTableQuery } from '@/types/table';
import { useTable } from './useTable';

function createTable() {
  const fetchData = vi.fn(async () => ({
    records: [{ id: '1' }],
    total: '1',
  }));
  const table = useTable<{ id: string }>({
    fetchData,
    filters: { keyword: 'lucidx' },
  });
  return { table, fetchData };
}

describe('useTable', () => {
  it('assembles the initial backend query and stores the page result', async () => {
    const { table, fetchData } = createTable();

    await table.load();

    expect(fetchData).toHaveBeenCalledWith({
      pageNum: 1,
      pageSize: 10,
      orderBy: undefined,
      orderDirection: undefined,
      filters: { keyword: 'lucidx' },
    });
    expect(table.rows.value).toEqual([{ id: '1' }]);
    expect(table.total.value).toBe('1');
  });

  it('assembles pagination parameters and resets the page on size change', async () => {
    const { table, fetchData } = createTable();

    await table.changePage(3);
    expect(fetchData.mock.lastCall?.[0]).toMatchObject({ pageNum: 3, pageSize: 10 });

    await table.changeSize(20);
    expect(fetchData.mock.lastCall?.[0]).toMatchObject({ pageNum: 1, pageSize: 20 });
  });

  it('maps the first sort item to orderBy and orderDirection', async () => {
    const { table, fetchData } = createTable();

    await table.changeSort([
      { field: 'created_at', direction: 'desc' },
      { field: 'name', direction: 'asc' },
    ]);

    expect(fetchData.mock.lastCall?.[0]).toMatchObject({
      pageNum: 1,
      orderBy: 'created_at',
      orderDirection: 'DESC',
    });
  });

  it('replaces filters and resets the page before loading', async () => {
    const { table, fetchData } = createTable();

    await table.changePage(4);
    await table.applyFilters({ status: 'ENABLED' });

    expect(fetchData.mock.lastCall?.[0]).toMatchObject({
      pageNum: 1,
      filters: { status: 'ENABLED' },
    });
  });

  it('ignores stale responses from earlier requests', async () => {
    let resolveFirst: ((value: { records: { id: string }[]; total: string }) => void) | undefined;
    const fetchData = vi
      .fn<(query: LxTableQuery) => Promise<{ records: { id: string }[]; total: string }>>()
      .mockImplementationOnce(
        () =>
          new Promise((resolve) => {
            resolveFirst = resolve;
          }),
      )
      .mockResolvedValueOnce({ records: [{ id: 'new' }], total: '1' });
    const table = useTable<{ id: string }>({ fetchData });

    const first = table.load();
    const second = table.load();
    await second;
    resolveFirst?.({ records: [{ id: 'old' }], total: '1' });
    await first;

    expect(table.rows.value).toEqual([{ id: 'new' }]);
  });
});
