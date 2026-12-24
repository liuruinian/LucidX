import { flushPromises, mount } from '@vue/test-utils';
import { defineComponent, h } from 'vue';
import { createMemoryHistory, createRouter, type Router } from 'vue-router';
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

function mountTableHost(router: Router, setup: () => void) {
  const host = defineComponent({
    setup() {
      setup();
      return () => h('div');
    },
  });
  return mount(host, { global: { plugins: [router] } });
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

  it('restores valid URL state and keeps unrelated query parameters', async () => {
    const fetchData = vi.fn(async () => ({ records: [], total: '0' }));
    const router = createRouter({
      history: createMemoryHistory(),
      routes: [{ path: '/list', name: 'list', component: { template: '<div />' } }],
    });
    await router.push(
      '/list?keep=1&user_page=3&user_size=20&user_sort=name&user_direction=desc&user_keyword=alpha',
    );
    await router.isReady();
    let table!: ReturnType<typeof useTable<{ id: string }>>;
    const wrapper = mountTableHost(router, () => {
      table = useTable<{ id: string }>({
        urlKey: 'user',
        fetchData,
        filters: { status: 'ACTIVE' },
      });
    });
    await flushPromises();

    expect(table.query.value).toEqual({
      pageNum: 3,
      pageSize: 20,
      orderBy: 'name',
      orderDirection: 'DESC',
      filters: { status: 'ACTIVE', keyword: 'alpha' },
    });
    expect(router.currentRoute.value.query.keep).toBe('1');
    wrapper.unmount();
  });

  it('writes table state with replace semantics and ignores invalid URL values', async () => {
    const fetchData = vi.fn(async () => ({ records: [], total: '0' }));
    const router = createRouter({
      history: createMemoryHistory(),
      routes: [{ path: '/list', name: 'list', component: { template: '<div />' } }],
    });
    await router.push('/list?keep=1&user_page=0&user_size=9999&user_direction=sideways');
    await router.isReady();
    let table!: ReturnType<typeof useTable<{ id: string }>>;
    const wrapper = mountTableHost(router, () => {
      table = useTable<{ id: string }>({ urlKey: 'user', fetchData });
    });
    await flushPromises();

    expect(table.pageNum.value).toBe(1);
    expect(table.pageSize.value).toBe(10);
    await table.changeSize(20);
    await table.changeSort([{ field: 'name', direction: 'desc' }]);
    await table.applyFilters({ keyword: 'alpha', status: 'ACTIVE' });
    await table.changePage(3);
    await flushPromises();

    expect(router.currentRoute.value.query).toMatchObject({
      keep: '1',
      user_page: '3',
      user_size: '20',
      user_sort: 'name',
      user_direction: 'desc',
      user_keyword: 'alpha',
      user_status: 'ACTIVE',
    });
    wrapper.unmount();
  });

  it('reloads when browser navigation changes the list query', async () => {
    const fetchData = vi.fn(async () => ({ records: [], total: '0' }));
    const router = createRouter({
      history: createMemoryHistory(),
      routes: [{ path: '/list', name: 'list', component: { template: '<div />' } }],
    });
    await router.push('/list?user_page=2');
    await router.isReady();
    let table!: ReturnType<typeof useTable<{ id: string }>>;
    const wrapper = mountTableHost(router, () => {
      table = useTable<{ id: string }>({ urlKey: 'user', fetchData });
    });
    await flushPromises();

    await router.push('/list?user_page=4&user_keyword=remote');
    await flushPromises();

    expect(table.pageNum.value).toBe(4);
    expect(table.filters.value.keyword).toBe('remote');
    expect(fetchData).toHaveBeenLastCalledWith(
      expect.objectContaining({ pageNum: 4, filters: { keyword: 'remote' } }),
    );
    wrapper.unmount();
  });

  it('isolates URL state between tables on the same route', async () => {
    const keyFetch = vi.fn(async () => ({ records: [], total: '0' }));
    const routeFetch = vi.fn(async () => ({ records: [], total: '0' }));
    const router = createRouter({
      history: createMemoryHistory(),
      routes: [{ path: '/list', name: 'list', component: { template: '<div />' } }],
    });
    await router.push('/list');
    await router.isReady();
    let keys!: ReturnType<typeof useTable<{ id: string }>>;
    let routes!: ReturnType<typeof useTable<{ id: string }>>;
    const wrapper = mountTableHost(router, () => {
      keys = useTable<{ id: string }>({ urlKey: 'apikey_keys', fetchData: keyFetch });
      routes = useTable<{ id: string }>({ urlKey: 'apikey_routes', fetchData: routeFetch });
    });
    await flushPromises();

    await keys.changePage(2);
    await flushPromises();
    expect(router.currentRoute.value.query.apikey_keys_page).toBe('2');
    expect(routes.pageNum.value).toBe(1);
    expect(routeFetch).not.toHaveBeenCalled();

    await routes.applyFilters({ keyword: 'route' });
    await flushPromises();
    expect(router.currentRoute.value.query.apikey_routes_keyword).toBe('route');
    expect(keys.filters.value).toEqual({});
    expect(keyFetch).toHaveBeenCalledTimes(1);
    wrapper.unmount();
  });

  it('records remote navigation load failures without an unhandled rejection', async () => {
    const failure = new Error('remote failed');
    const fetchData = vi
      .fn<(query: LxTableQuery) => Promise<{ records: { id: string }[]; total: string }>>()
      .mockResolvedValueOnce({ records: [], total: '0' })
      .mockRejectedValueOnce(failure);
    const router = createRouter({
      history: createMemoryHistory(),
      routes: [{ path: '/list', name: 'list', component: { template: '<div />' } }],
    });
    await router.push('/list?user_page=1');
    await router.isReady();
    let table!: ReturnType<typeof useTable<{ id: string }>>;
    const wrapper = mountTableHost(router, () => {
      table = useTable<{ id: string }>({ urlKey: 'user', fetchData });
    });
    await flushPromises();
    await table.load();

    await router.push('/list?user_page=2');
    await flushPromises();

    expect(table.error.value).toBe(failure);
    wrapper.unmount();
  });
});
