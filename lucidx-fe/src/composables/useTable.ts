import { computed, ref, shallowRef } from 'vue';
import type { LxSort, LxTablePage, LxTableQuery } from '@/types/table';

export interface UseTableOptions<T> {
  pageNum?: number;
  pageSize?: number;
  filters?: Record<string, unknown>;
  fetchData: (query: LxTableQuery) => Promise<LxTablePage<T>>;
}

export function useTable<T>(options: UseTableOptions<T>) {
  const pageNum = ref(Math.max(1, Math.floor(options.pageNum ?? 1)));
  const pageSize = ref(Math.max(1, Math.floor(options.pageSize ?? 10)));
  const sorts = ref<LxSort[]>([]);
  const filters = ref<Record<string, unknown>>({ ...options.filters });
  const rows = shallowRef<T[]>([]);
  const total = ref<number | string>(0);
  const loading = ref(false);
  const error = shallowRef<unknown>(null);
  let requestId = 0;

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
