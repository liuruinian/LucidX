<script generic="T extends object" lang="ts" setup>
import { computed, nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue';
import {
  type ColumnDef,
  getCoreRowModel,
  getSortedRowModel,
  type RowSelectionState,
  type SortingState,
  useVueTable,
} from '@tanstack/vue-table';
import type { LxSort } from '@/types/table';
import LxIcon from '@/components/ui/LxIcon.vue';
import type { LxColumn } from './tableTypes';

const props = withDefaults(
  defineProps<{
    rows: T[];
    columns: LxColumn<T>[];
    rowKey: (row: T) => string;
    label?: string;
    loading?: boolean;
    selectable?: boolean;
    density?: 'standard' | 'compact';
    maxHeight?: string;
    emptyText?: string;
    filtered?: boolean;
    sorts?: LxSort[];
    scrollMemoryKey?: string;
    rowDisabled?: (row: T) => boolean;
  }>(),
  {
    label: '数据表格',
    loading: false,
    selectable: false,
    density: 'standard',
    maxHeight: '520px',
    emptyText: undefined,
    filtered: false,
    sorts: undefined,
    scrollMemoryKey: undefined,
    rowDisabled: undefined,
  },
);

const emit = defineEmits<{
  'sort-change': [sort: LxSort[]];
  'selection-change': [ids: string[]];
  'row-click': [row: T];
}>();

const sorting = ref<SortingState>([]);
const selection = ref<RowSelectionState>({});
const scroll = ref<HTMLElement>();
const body = ref<HTMLTableSectionElement>();
const emptyLabel = computed(
  () => props.emptyText ?? (props.filtered ? '没有匹配的记录，请调整筛选条件' : '暂无数据'),
);
let restoredKey = '';

const WIDTH_TOKENS: Record<string, number> = {
  short: 96,
  medium: 140,
  long: 200,
  wide: 280,
  flex: 200,
};

const definitions = computed<ColumnDef<T, unknown>[]>(() =>
  props.columns.map((column) => ({
    id: column.id,
    header: column.header,
    size: column.width === 'auto' ? 0 : columnSize(column),
    accessorFn: (row: T) => (column.value ? column.value(row) : column.key ? row[column.key] : ''),
    enableSorting: !!column.sortable,
    sortDescFirst: false,
  })),
);

const table = useVueTable({
  get data() {
    return props.rows;
  },
  get columns() {
    return definitions.value;
  },
  getRowId: props.rowKey,
  getCoreRowModel: getCoreRowModel(),
  getSortedRowModel: getSortedRowModel(),
  manualSorting: true,
  enableRowSelection: (row) => !props.rowDisabled?.(row.original),
  state: {
    get sorting() {
      return sorting.value;
    },
    get rowSelection() {
      return selection.value;
    },
  },
  onSortingChange(updater) {
    sorting.value = typeof updater === 'function' ? updater(sorting.value) : updater;
    emit(
      'sort-change',
      sorting.value.map((item) => ({
        field: props.columns.find((column) => column.id === item.id)?.sortField ?? item.id,
        direction: item.desc ? 'desc' : 'asc',
      })),
    );
  },
  onRowSelectionChange(updater) {
    selection.value = typeof updater === 'function' ? updater(selection.value) : updater;
    emit(
      'selection-change',
      Object.keys(selection.value).filter((id) => selection.value[id]),
    );
  },
});

watch(
  () => props.sorts,
  (sorts) => {
    if (!sorts) return;
    sorting.value = sorts.flatMap((sort) => {
      const column = props.columns.find(
        (candidate) => (candidate.sortField ?? candidate.id) === sort.field,
      );
      return column ? [{ id: column.id, desc: sort.direction === 'desc' }] : [];
    });
  },
  { immediate: true, deep: true },
);

const tableRows = computed(() => table.getRowModel().rows);
const allSelected = computed(() => table.getIsAllPageRowsSelected());
const someSelected = computed(() => table.getIsSomePageRowsSelected());

function valueOf(row: T, column: LxColumn<T>) {
  return column.value ? column.value(row) : column.key ? row[column.key] : '';
}

function widthOf(column: LxColumn<T>) {
  if (column.width === 'auto') return 0;
  return columnSize(column);
}

function columnSize(column: LxColumn<T>) {
  return typeof column.width === 'number'
    ? column.width
    : (WIDTH_TOKENS[column.width ?? 'medium'] ?? 140);
}

function widthStyle(column: LxColumn<T>) {
  return column.width === 'auto'
    ? { width: 'auto', minWidth: 'max-content' }
    : { width: `${widthOf(column)}px`, minWidth: `${widthOf(column)}px` };
}

function storageKey() {
  return props.scrollMemoryKey ? `lucidx-table-scroll:${props.scrollMemoryKey}` : '';
}

function restoreScroll() {
  const key = storageKey();
  if (!key || props.loading || restoredKey === key || !scroll.value) return;
  try {
    const saved = Number(window.sessionStorage.getItem(key) ?? '0');
    if (Number.isFinite(saved) && saved >= 0) scroll.value.scrollTop = saved;
  } catch {
    // 滚动记忆不可用时不影响表格阅读。
  }
  restoredKey = key;
}

function saveScroll() {
  const key = storageKey();
  if (!key || !scroll.value) return;
  try {
    window.sessionStorage.setItem(key, String(scroll.value.scrollTop));
  } catch {
    // 滚动记忆不可用时不影响表格阅读。
  }
}

onMounted(() => {
  window.addEventListener('pagehide', saveScroll);
  void nextTick(restoreScroll);
});
watch(
  () => [props.loading, props.scrollMemoryKey],
  () => nextTick(restoreScroll),
);
onBeforeUnmount(() => {
  window.removeEventListener('pagehide', saveScroll);
  saveScroll();
});

function sortState(column: LxColumn<T>) {
  const state = table.getColumn(column.id)?.getIsSorted();
  return state === 'asc' ? 'ascending' : state === 'desc' ? 'descending' : 'none';
}

function toggleAll(event: Event) {
  table.toggleAllPageRowsSelected((event.target as HTMLInputElement).checked);
}

function clickRow(row: T, event: MouseEvent) {
  if (
    event.target instanceof Element &&
    event.target.closest('button, a, input, select, textarea, label')
  ) {
    return;
  }
  emit('row-click', row);
}

defineExpose({
  clearSelection: () => table.resetRowSelection(),
  setSelection: (ids: string[]) => {
    selection.value = Object.fromEntries(ids.map((id) => [id, true]));
  },
  getBodyElement: () => body.value,
  getScrollElement: () => scroll.value,
  scrollToStart: () => scroll.value?.scrollTo({ top: 0 }),
});

defineOptions({ name: 'LxDataTable' });
</script>

<template>
  <div :aria-busy="loading || undefined" :data-density="density" class="lx-data-table">
    <div
      ref="scroll"
      :aria-label="`${label}，可横向滚动`"
      :style="{ maxHeight }"
      class="lx-data-table__scroll"
      tabindex="0"
    >
      <table
        :style="{ minWidth: `${table.getTotalSize() + (selectable ? 44 : 0)}px` }"
        class="lx-data-table__table"
      >
        <thead>
          <tr>
            <th v-if="selectable" class="lx-data-table__selection">
              <input
                :checked="allSelected"
                :indeterminate.prop="someSelected"
                aria-label="选择全部行"
                type="checkbox"
                @change="toggleAll"
              />
            </th>
            <th
              v-for="column in columns"
              :key="column.id"
              :aria-sort="column.sortable ? sortState(column) : undefined"
              :data-column="column.id"
              :data-align="column.align || 'left'"
              :style="widthStyle(column)"
            >
              <button
                v-if="column.sortable"
                class="lx-data-table__sort"
                type="button"
                @click="table.getColumn(column.id)?.toggleSorting()"
              >
                {{ column.header }}
                <span
                  :data-direction="table.getColumn(column.id)?.getIsSorted() || 'none'"
                  aria-hidden="true"
                  class="lx-data-table__sort-indicator"
                />
              </button>
              <span v-else>{{ column.header }}</span>
            </th>
          </tr>
        </thead>
        <tbody ref="body">
          <tr
            v-for="row in loading ? [] : tableRows"
            :key="row.id"
            :data-selected="row.getIsSelected() || undefined"
            @click="clickRow(row.original, $event)"
          >
            <td v-if="selectable" class="lx-data-table__selection">
              <input
                :aria-label="`选择第 ${row.index + 1} 行`"
                :checked="row.getIsSelected()"
                :disabled="!row.getCanSelect()"
                type="checkbox"
                @change="row.toggleSelected()"
                @click.stop
              />
            </td>
            <td
              v-for="column in columns"
              :key="column.id"
              :data-align="column.align || 'left'"
              :data-mono="column.mono || undefined"
              :data-column="column.id"
            >
              <slot
                v-if="column.slot"
                :name="column.slot"
                :row="row.original"
                :value="valueOf(row.original, column)"
              />
              <span v-else :title="String(valueOf(row.original, column))">{{
                valueOf(row.original, column)
              }}</span>
            </td>
          </tr>
          <tr
            v-for="rowIndex in loading ? 6 : []"
            :key="`skeleton-${rowIndex}`"
            class="lx-data-table__skeleton-row"
          >
            <td v-if="selectable" class="lx-data-table__selection">
              <span class="lx-data-table__skeleton lx-data-table__skeleton--check" />
            </td>
            <td v-for="(column, columnIndex) in columns" :key="column.id">
              <span
                :style="{ width: `${54 + ((columnIndex * 13 + rowIndex * 7) % 34)}%` }"
                class="lx-data-table__skeleton"
              />
            </td>
          </tr>
          <tr v-if="!loading && tableRows.length === 0">
            <td :colspan="columns.length + (selectable ? 1 : 0)" class="lx-data-table__state">
              <slot name="empty">
                <div class="lx-data-table__empty">
                  <span aria-hidden="true" class="lx-data-table__empty-icon">
                    <LxIcon :size="18" :name="filtered ? 'search' : 'grid'" />
                  </span>
                  <span>{{ emptyLabel }}</span>
                </div>
              </slot>
            </td>
          </tr>
        </tbody>
      </table>
    </div>
  </div>
</template>

<style lang="scss" scoped>
.lx-data-table {
  overflow: hidden;
  border: 1px solid var(--c-line);
  border-radius: var(--c-r-md);
  background: var(--c-paper);

  &[data-density='compact'] {
    --lx-row-height: var(--c-h-row-compact);
  }

  &__scroll {
    overflow: auto;
    overscroll-behavior: contain;
  }

  &__table {
    width: 100%;
    border-collapse: separate;
    border-spacing: 0;
    font-size: var(--c-text-lg);
    font-variant-numeric: tabular-nums;
  }

  thead {
    position: sticky;
    top: 0;
    z-index: 1;
    background: var(--c-paper);
  }

  th,
  td {
    height: var(--lx-row-height, var(--c-h-row));
    padding: var(--c-s3);
    border-bottom: 1px solid var(--c-line);
    color: var(--c-ink-700);
    text-align: left;
    white-space: nowrap;
  }

  th {
    height: 40px;
    color: var(--c-ink-500);
    font-size: var(--c-text-sm);
    font-weight: 400;
  }

  tbody tr:last-child td {
    border-bottom: 0;
  }

  tbody tr:hover:not(:has(td.lx-data-table__state)):not(.lx-data-table__skeleton-row) {
    background: color-mix(in srgb, var(--c-brand-50) 42%, transparent);
  }

  tbody tr[data-selected] {
    background: var(--c-brand-50);
  }

  [data-align='center'] {
    text-align: center;
  }

  [data-align='right'] {
    text-align: right;
  }

  [data-mono] {
    font-family: var(--c-font-mono);
    font-variant-numeric: tabular-nums;
  }

  &__selection {
    width: 44px;
    min-width: 44px;
    text-align: center;
  }

  &__sort {
    display: inline-flex;
    padding: 0;
    align-items: center;
    gap: var(--c-s1);
    border: 0;
    background: transparent;
    color: inherit;
    font: inherit;
    cursor: pointer;
  }

  &__sort-indicator {
    width: 0;
    height: 0;
    border-right: 4px solid transparent;
    border-bottom: 4px solid var(--c-ink-400);
    border-left: 4px solid transparent;
    opacity: 0.45;

    &[data-direction='asc'] {
      border-bottom: 0;
      border-top: 4px solid var(--c-brand-600);
      opacity: 1;
    }

    &[data-direction='desc'] {
      border-top: 0;
      border-bottom: 4px solid var(--c-brand-600);
      opacity: 1;
    }
  }

  &__state {
    height: 168px;
    color: var(--c-ink-500);
    font-size: var(--c-text-lg);
    text-align: center;
  }

  &__empty {
    display: grid;
    justify-items: center;
    gap: var(--c-s2);
  }

  &__empty-icon {
    display: grid;
    width: 36px;
    height: 36px;
    place-items: center;
    border-radius: 50%;
    background: var(--c-sunken);
    color: var(--c-ink-500);
  }

  &__skeleton {
    display: block;
    width: 72%;
    height: 10px;
    border-radius: 3px;
    background: var(--c-line-strong);
    animation: lx-data-table-pulse 1.2s ease-in-out infinite alternate;

    &--check {
      width: 15px;
      height: 15px;
      margin: auto;
    }
  }
}

@media (pointer: coarse) {
  .lx-data-table[data-density='compact'] {
    --lx-row-height: var(--c-h-row);
  }
}

@media (prefers-reduced-motion: reduce) {
  .lx-data-table__skeleton {
    animation: none;
    opacity: 1;
  }
}

@keyframes lx-data-table-pulse {
  from {
    opacity: 0.55;
  }
  to {
    opacity: 1;
  }
}
</style>
