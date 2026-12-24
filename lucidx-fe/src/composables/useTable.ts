import { computed, getCurrentInstance, nextTick, ref, shallowRef, watch } from 'vue';
import type { LocationQuery, Router } from 'vue-router';
import type { LxSort, LxTablePage, LxTableQuery } from '@/types/table';

export interface UseTableOptions<T> {
  pageNum?: number;
  pageSize?: number;
  filters?: Record<string, unknown>;
  fetchData: (query: LxTableQuery) => Promise<LxTablePage<T>>;
  urlKey?: string;
}

export function useTable<T>(options: UseTableOptions<T>) {
  const instance = getCurrentInstance();
  const router =
    (instance?.appContext.config.globalProperties.$router as Router | undefined) ?? null;
  const prefix = options.urlKey ? `${options.urlKey}_` : '';
  const reserved = new Set([
    `${prefix}page`,
    `${prefix}size`,
    `${prefix}sort`,
    `${prefix}direction`,
  ]);
  const initial = readUrlState(router, prefix, reserved);
  const pageNum = ref(initial.pageNum ?? Math.max(1, Math.floor(options.pageNum ?? 1)));
  const pageSize = ref(initial.pageSize ?? Math.max(1, Math.floor(options.pageSize ?? 10)));
  const sorts = ref<LxSort[]>(initial.sorts);
  const filters = ref<Record<string, unknown>>({ ...options.filters, ...initial.filters });
  const rows = shallowRef<T[]>([]);
  const total = ref<number | string>(0);
  const loading = ref(false);
  const error = shallowRef<unknown>(null);
  let requestId = 0;
  let applyingRemote = false;
  let writingUrl = false;
  let lastWrittenSignature = '';

  const query = computed<LxTableQuery>(() => {
    const firstSort = sorts.value[0];
    return {
      pageNum: pageNum.value,
      pageSize: pageSize.value,
      orderBy: firstSort?.field,
      orderDirection: firstSort?.direction.toUpperCase() as 'ASC' | 'DESC' | undefined,
      filters: { ...filters.value },
    };
  });

  async function load() {
    const currentRequest = ++requestId;
    loading.value = true;
    error.value = null;

    try {
      const result = await options.fetchData({
        ...query.value,
        filters: { ...query.value.filters },
      });
      if (currentRequest !== requestId) return undefined;

      rows.value = result.records ?? [];
      total.value = result.total ?? 0;
      return result;
    } catch (cause) {
      if (currentRequest === requestId) error.value = cause;
      throw cause;
    } finally {
      if (currentRequest === requestId) loading.value = false;
    }
  }

  if (router && prefix) {
    lastWrittenSignature = tableUrlSignature(router.currentRoute.value.query, prefix);
    watch(
      [pageNum, pageSize, sorts, filters],
      () => {
        if (applyingRemote) return;
        const nextQuery = buildUrlQuery(router.currentRoute.value.query, prefix, reserved, {
          pageNum: pageNum.value,
          pageSize: pageSize.value,
          sorts: sorts.value,
          filters: filters.value,
        });
        lastWrittenSignature = tableUrlSignature(nextQuery, prefix);
        writingUrl = true;
        void router
          .replace({
            path: router.currentRoute.value.path,
            query: nextQuery,
            hash: router.currentRoute.value.hash,
          })
          .finally(() => {
            writingUrl = false;
          });
      },
      { deep: true, flush: 'post' },
    );
    watch(
      () => tableUrlSignature(router.currentRoute.value.query, prefix),
      () => {
        if (writingUrl || applyingRemote) return;
        if (tableUrlSignature(router.currentRoute.value.query, prefix) === lastWrittenSignature)
          return;
        const remote = readUrlState(router, prefix, reserved);
        applyingRemote = true;
        pageNum.value = remote.pageNum ?? Math.max(1, Math.floor(options.pageNum ?? 1));
        pageSize.value = remote.pageSize ?? Math.max(1, Math.floor(options.pageSize ?? 10));
        sorts.value = remote.sorts;
        filters.value = remote.filters;
        nextTick(() => {
          applyingRemote = false;
        });
        void load().catch(() => undefined);
      },
      { flush: 'post' },
    );
  }

  async function changePage(value: number) {
    const next = Math.floor(value);
    if (!Number.isFinite(next) || next < 1 || next === pageNum.value) return undefined;
    pageNum.value = next;
    return load();
  }

  async function changeSize(value: number) {
    const next = Math.floor(value);
    if (!Number.isFinite(next) || next < 1 || next === pageSize.value) return undefined;
    pageSize.value = next;
    pageNum.value = 1;
    return load();
  }

  async function changeSort(value: LxSort[]) {
    sorts.value = value.map((sort) => ({ ...sort }));
    pageNum.value = 1;
    return load();
  }

  async function applyFilters(value: Record<string, unknown>) {
    filters.value = { ...value };
    pageNum.value = 1;
    return load();
  }

  async function resetFilters(value: Record<string, unknown> = {}) {
    filters.value = { ...value };
    pageNum.value = 1;
    return load();
  }

  return {
    pageNum,
    pageSize,
    sorts,
    filters,
    rows,
    total,
    loading,
    error,
    query,
    load,
    changePage,
    changeSize,
    changeSort,
    applyFilters,
    resetFilters,
  };
}

function tableUrlSignature(query: Record<string, unknown>, prefix: string) {
  return serializeQuery(
    Object.fromEntries(Object.entries(query).filter(([key]) => key.startsWith(prefix))),
  );
}

interface UrlTableState {
  pageNum?: number;
  pageSize?: number;
  sorts: LxSort[];
  filters: Record<string, unknown>;
}

function readUrlState(router: Router | null, prefix: string, reserved: Set<string>): UrlTableState {
  if (!router || !prefix) return { sorts: [], filters: {} };
  const query = router.currentRoute.value.query;
  const filters: Record<string, unknown> = {};
  for (const [key, value] of Object.entries(query)) {
    if (!key.startsWith(prefix) || reserved.has(key)) continue;
    const filterKey = key.slice(prefix.length);
    if (!filterKey || !/^[a-zA-Z][a-zA-Z0-9_:-]*$/.test(filterKey)) continue;
    const text = queryText(value);
    if (text) filters[filterKey] = text;
  }
  const direction = queryText(query[`${prefix}direction`]).toLowerCase();
  const sort = queryText(query[`${prefix}sort`]);
  return {
    pageNum: query[`${prefix}page`] == null ? undefined : positiveInt(query[`${prefix}page`], 1),
    pageSize:
      query[`${prefix}size`] == null ? undefined : positiveInt(query[`${prefix}size`], 10, 200),
    sorts:
      sort && (direction === 'asc' || direction === 'desc') ? [{ field: sort, direction }] : [],
    filters,
  };
}

function buildUrlQuery(
  current: LocationQuery,
  prefix: string,
  reserved: Set<string>,
  state: {
    pageNum: number;
    pageSize: number;
    sorts: LxSort[];
    filters: Record<string, unknown>;
  },
) {
  const query = { ...current };
  for (const key of Object.keys(query)) {
    if (key.startsWith(prefix)) delete query[key];
  }
  if (state.pageNum > 1) query[`${prefix}page`] = String(state.pageNum);
  if (state.pageSize !== 10) query[`${prefix}size`] = String(state.pageSize);
  const first = state.sorts[0];
  if (first) {
    query[`${prefix}sort`] = first.field;
    query[`${prefix}direction`] = first.direction;
  }
  for (const [key, value] of Object.entries(state.filters)) {
    const text = scalarText(value);
    if (!reserved.has(`${prefix}${key}`) && text) query[`${prefix}${key}`] = text;
  }
  return query;
}

function positiveInt(value: unknown, fallback: number, maximum = Number.MAX_SAFE_INTEGER) {
  const text = queryText(value);
  if (!/^[1-9][0-9]*$/.test(text)) return fallback;
  const parsed = Number(text);
  return Number.isSafeInteger(parsed) && parsed <= maximum ? parsed : fallback;
}

function queryText(value: unknown) {
  if (typeof value === 'string') return value.trim();
  if (Array.isArray(value) && typeof value[0] === 'string') return value[0].trim();
  return '';
}

function scalarText(value: unknown) {
  if (typeof value === 'string') return value.trim();
  if (typeof value === 'number' && Number.isFinite(value)) return String(value);
  if (typeof value === 'boolean') return String(value);
  return '';
}

function serializeQuery(query: Record<string, unknown>) {
  return JSON.stringify(Object.entries(query).sort(([left], [right]) => left.localeCompare(right)));
}
