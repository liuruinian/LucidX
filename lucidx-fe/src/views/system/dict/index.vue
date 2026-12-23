<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue';
import { exportDictCsv, getDictPage } from '@/api/dict';
import { LxDataTable, type LxColumn } from '@/components/data';
import LxPagination from '@/components/data/LxPagination.vue';
import LxPageHeader from '@/components/patterns/LxPageHeader.vue';
import LxButton from '@/components/ui/LxButton.vue';
import LxIcon from '@/components/ui/LxIcon.vue';
import LxInput from '@/components/ui/LxInput.vue';
import LxSelect from '@/components/ui/LxSelect.vue';
import LxStatusTag from '@/components/ui/LxStatusTag.vue';
import { useTable } from '@/composables/useTable';
import { toast } from '@/composables/useToast';
import { useAuthStore } from '@/stores/auth';
import { useDictStore } from '@/stores/dict';
import type { DictItem, DictType } from '@/types/system';
import DictConfirmDialog from './components/DictConfirmDialog.vue';
import DictEditorDialog from './components/DictEditorDialog.vue';
import DictImportDialog from './components/DictImportDialog.vue';
import {
  download,
  errorMessage,
  statuses,
  type Change,
  type Editor,
  type Operation,
} from './dictionary';

defineOptions({ name: 'DictView' });
const store = useDictStore();
const auth = useAuthStore();
const canRead = computed(() => auth.hasPermission('system:dict:list'));
const compatible = computed(
  () => store.types.every((t) => !!t.revision) && rows.value.every((r) => !!r.revision),
);
const platform = computed(
  () =>
    canRead.value &&
    compatible.value &&
    auth.profile?.tenantCode === 'platform' &&
    !auth.actingTenantCode,
);
const create = computed(() => platform.value && auth.hasPermission('system:dict:create'));
const edit = computed(() => platform.value && auth.hasPermission('system:dict:update'));
const remove = computed(() => platform.value && auth.hasPermission('system:dict:delete'));
const readOnly = computed(() => !create.value && !edit.value && !remove.value);

const typeKeyword = ref('');
const typeStatus = ref('');
const activeCode = ref('');
const loadingTypes = ref(false);
const visible = computed(() => {
  const q = typeKeyword.value.trim().toLowerCase();
  return store.types.filter(
    (t) =>
      (!typeStatus.value || typeStatus.value === t.status) &&
      (!q || t.typeName.toLowerCase().includes(q) || t.typeCode.toLowerCase().includes(q)),
  );
});
const current = computed(() => visible.value.find((t) => t.typeCode === activeCode.value));
const typeList = ref<HTMLElement>();
const expanded = ref(false);
const longProfile = computed(
  () =>
    !!current.value &&
    (current.value.typeName.length > 28 ||
      (current.value.description?.length ?? 0) > 80 ||
      current.value.description?.includes('\n')),
);
const choices = [{ value: '', label: '全部状态' }, ...statuses];

const keyword = ref('');
const status = ref('');
const checked = ref<string[]>([]);
const exporting = ref(false);
const created = ref<Change['created']>();
const editor = ref<Editor>();
const operation = ref<Operation>();
const importing = ref<DictType>();
const table = ref<{
  clearSelection: () => void;
  getScrollElement: () => HTMLElement | undefined;
}>();
const {
  rows,
  loading,
  error,
  filters,
  pageNum,
  pageSize,
  total,
  load,
  applyFilters,
  sorts,
  query,
} = useTable<DictItem>({ fetchData: getDictPage });
const busy = computed(() => loading.value || loadingTypes.value || exporting.value);
const changed = computed(
  () =>
    keyword.value.trim() !== (filters.value.keyword ?? '') ||
    status.value !== (filters.value.status ?? ''),
);
const selected = computed(() => {
  const ids = new Set(checked.value);
  return rows.value.filter((r) => r.typeCode === activeCode.value && ids.has(r.id));
});
const toEnable = computed(() => selected.value.filter((r) => r.status === 'DISABLED'));
const toDisable = computed(() => selected.value.filter((r) => r.status === 'ACTIVE'));
const canDeleteRows = computed(
  () => remove.value && !current.value?.systemFlag && !selected.value.some((row) => row.systemFlag),
);

const columns = computed<LxColumn<DictItem>[]>(() => [
  { id: 'label', header: '标签', key: 'label', slot: 'label', sortable: true, width: 116 },
  {
    id: 'value',
    header: '值',
    key: 'value',
    mono: true,
    slot: 'value',
    sortable: true,
    width: 118,
  },
  {
    id: 'sortNo',
    header: '排序',
    key: 'sortNo',
    align: 'right',
    sortable: true,
    width: rows.value.some((r) => r.sortNo > 999999) ? 104 : 68,
  },
  { id: 'status', header: '状态', key: 'status', slot: 'status', sortable: true, width: 74 },
  { id: 'remark', header: '备注', key: 'remark', slot: 'remark', width: 130 },
  {
    id: 'actions',
    header: '操作',
    slot: 'actions',
    width: 66 + (edit.value ? 48 : 0) + (remove.value && !current.value?.systemFlag ? 52 : 0),
  },
]);

function clearSelection() {
  checked.value = [];
  table.value?.clearSelection();
}
function resetScroll() {
  const el = table.value?.getScrollElement();
  if (el) el.scrollTop = 0;
}

async function readItems(search = false) {
  if (!current.value || !canRead.value) return;
  clearSelection();
  resetScroll();
  try {
    const result = search
      ? await applyFilters({
          typeCode: activeCode.value,
          keyword: keyword.value.trim(),
          status: status.value,
        })
      : await load();
    if (!result) return;
    const last = Math.max(1, Math.ceil(Number(result.total) / pageSize.value));
    if (pageNum.value > last) {
      pageNum.value = last;
      if (Number(result.total) > 0) await load();
    }
    if (created.value && rows.value.some((row) => row.id === created.value?.id))
      created.value = undefined;
  } catch {
    // useTable 只报告最后一次请求的错误。保留已提交条件供重试。
  }
}
function search(reset = false) {
  if (reset) {
    keyword.value = '';
    status.value = '';
  }
  created.value = undefined;
  void readItems(true);
}
async function choose(type?: DictType) {
  clearSelection();
  expanded.value = false;
  activeCode.value = type?.typeCode ?? '';
  created.value = undefined;
  keyword.value = '';
  status.value = '';
  sorts.value = [];
  if (type) await readItems(true);
}
function reconcile() {
  if (!current.value) void choose(visible.value[0]);
}
watch([typeKeyword, typeStatus], reconcile);
watch(
  [current, visible],
  () => {
    const list = typeList.value;
    const active = list?.querySelector<HTMLElement>('[aria-pressed=true]');
    if (!list || !active) return;
    const parent = list.getBoundingClientRect(),
      child = active.getBoundingClientRect();
    if (child.top < parent.top) list.scrollTop += child.top - parent.top;
    else if (child.bottom > parent.bottom) list.scrollTop += child.bottom - parent.bottom;
  },
  { flush: 'post' },
);
function resetTypes() {
  typeKeyword.value = '';
  typeStatus.value = '';
}
async function refresh() {
  if (loadingTypes.value || !canRead.value) return;
  loadingTypes.value = true;
  clearSelection();
  const id = current.value?.id;
  try {
    await store.loadTypes(true);
    if (!current.value || id !== current.value.id) await choose(current.value ?? visible.value[0]);
    else await readItems();
  } catch {
    // 读取失败时 store 会清除旧树并设置 typesFailed。
  } finally {
    loadingTypes.value = false;
  }
}
async function saved(change?: Change) {
  operation.value = undefined;
  editor.value = undefined;
  clearSelection();
  if (change) toast(change.message, { type: 'success' });
  if (store.typesFailed) return;
  if (change?.typeCode) {
    const type = store.types.find((t) => t.typeCode === change.typeCode);
    if (type && !visible.value.includes(type)) resetTypes();
    if (type && activeCode.value !== type.typeCode) {
      await choose(type);
      return;
    }
  }
  if (!current.value) {
    await choose(visible.value[0]);
    return;
  }
  created.value = change?.created;
  if (created.value) pageNum.value = 1;
  await readItems();
}
function showCreated() {
  keyword.value = created.value?.value ?? '';
  status.value = '';
  search();
}
function closeAndRefresh() {
  editor.value = undefined;
  operation.value = undefined;
  void refresh();
}
function batch(action: DictItem['status'] | 'delete') {
  const type = current.value;
  if (!type || busy.value || error.value || !selected.value.length) return;
  if (action === 'delete' && canDeleteRows.value) {
    operation.value = { kind: 'removeMany', type, rows: [...selected.value] };
  } else if (action !== 'delete' && edit.value) {
    const targets = action === 'ACTIVE' ? toEnable.value : toDisable.value;
    if (targets.length)
      operation.value = { kind: 'status', type, rows: [...targets], status: action };
  }
}
async function exportCsv(onlySelected: boolean) {
  const type = current.value;
  if (!type || busy.value || error.value || !canRead.value) return;
  const ids = onlySelected ? selected.value.map((row) => row.id) : undefined;
  if (ids && !ids.length) return;
  exporting.value = true;
  try {
    const blob = await exportDictCsv({
      typeCode: type.typeCode,
      keyword: String(filters.value.keyword ?? '') || undefined,
      status: String(filters.value.status ?? '') || undefined,
      ids,
      orderBy: query.value.orderBy,
      orderDirection: query.value.orderDirection,
    });
    download(blob, 'dict-' + type.typeCode + (onlySelected ? '-selected' : '') + '.csv');
    toast('已导出' + (onlySelected ? '勾选的字典项' : '当前查询结果'), { type: 'success' });
  } catch (cause) {
    toast(errorMessage(cause, '导出失败，请重新查询后重试。'), { type: 'error' });
  } finally {
    exporting.value = false;
  }
}
onMounted(refresh);
</script>
<template>
  <div class="dict-page">
    <LxPageHeader
      title="字典管理"
      :subtitle="
        readOnly
          ? '各企业共享全局字典，当前身份可查询和导出。'
          : '统一维护各企业共享的业务选项。修改标签、值或状态会影响所有使用方。'
      "
    >
      <template #actions>
        <LxButton
          v-if="canRead"
          icon-only
          aria-label="刷新字典"
          title="刷新字典"
          :disabled="busy"
          @click="refresh"
          ><LxIcon name="refresh" :size="16"
        /></LxButton>
        <LxButton v-if="create && edit" :disabled="busy || !current" @click="importing = current"
          >导入 CSV</LxButton
        >
        <LxButton
          v-if="create"
          :disabled="loadingTypes || store.typesFailed"
          @click="editor = { kind: 'type' }"
          >新建类型</LxButton
        >
        <LxButton
          v-if="create"
          variant="primary"
          :disabled="busy || !current || !!error"
          @click="current && (editor = { kind: 'item', type: current })"
          >新建字典项</LxButton
        >
      </template>
    </LxPageHeader>
    <div v-if="!canRead" role="alert" class="notice error">当前账号没有查看字典的权限。</div>
    <div v-else-if="store.typesFailed" class="notice error" role="alert">
      字典类型加载失败，请重新读取。
      <LxButton size="sm" @click="refresh">重新加载</LxButton>
    </div>
    <div v-else-if="loadingTypes && !store.types.length" class="state" role="status">
      正在加载字典类型…
    </div>
    <div v-else-if="!store.types.length" class="state">
      <h2>还没有字典类型</h2>
      <p>{{ create ? '请先新建类型，再添加字典项。' : '请联系平台管理员维护全局字典。' }}</p>
    </div>
    <div v-else class="workspace" :aria-busy="loadingTypes || undefined">
      <aside class="sidebar" aria-label="字典类型">
        <header>
          <h2>字典类型</h2>
          <span>{{ visible.length }} / {{ store.types.length }}</span>
          <LxButton v-if="typeKeyword || typeStatus" size="sm" variant="ghost" @click="resetTypes"
            >清除筛选</LxButton
          >
        </header>
        <div class="type-filters">
          <LxInput
            v-model="typeKeyword"
            aria-label="搜索字典类型"
            :disabled="loadingTypes"
            placeholder="搜索类型编码或名称"
            clearable
          />
          <LxSelect
            v-model="typeStatus"
            :disabled="loadingTypes"
            label="类型状态"
            :options="choices"
          />
        </div>
        <div ref="typeList" class="type-list">
          <button
            v-for="type in visible"
            :key="type.id"
            class="dict-type"
            type="button"
            :aria-pressed="current?.id === type.id"
            :disabled="loadingTypes"
            :title="type.typeName + ' · ' + type.typeCode"
            @click="type.id !== current?.id && choose(type)"
          >
            <span class="type-text"
              ><strong>{{ type.typeName }}</strong
              ><code>{{ type.typeCode }}</code></span
            >
            <span v-if="type.status === 'DISABLED'" class="stopped">停用</span>
            <span class="counter">{{ type.itemCount }}</span>
          </button>
        </div>
      </aside>
      <section class="main">
        <template v-if="current">
          <header class="type-heading" :class="{ compact: longProfile && !expanded }">
            <div class="identity">
              <h2>{{ current.typeName }}</h2>
              <LxStatusTag :status="current.status" />
              <span v-if="current.systemFlag" class="built-in">系统内置</span>
              <code>{{ current.typeCode }}</code>
            </div>
            <div v-if="edit || remove || longProfile" class="type-actions">
              <LxButton
                v-if="longProfile"
                variant="ghost"
                size="sm"
                :aria-expanded="expanded"
                @click="expanded = !expanded"
                >{{ expanded ? '收起资料' : '展开资料' }}</LxButton
              >
              <LxButton
                v-if="edit"
                size="sm"
                variant="ghost"
                :disabled="busy"
                @click="editor = { kind: 'type', type: current }"
                >编辑类型</LxButton
              >
              <LxButton
                v-if="remove && !current.systemFlag"
                size="sm"
                variant="danger"
                :disabled="busy || Number(current.itemCount) !== 0 || !!error || Number(total) > 0"
                :title="Number(current.itemCount) ? '请先处理此类型下的全部字典项' : undefined"
                @click="operation = { kind: 'removeType', type: current }"
                >删除类型</LxButton
              >
            </div>
            <p v-if="current.description" class="description">{{ current.description }}</p>
          </header>
          <div v-if="!compatible && !busy" class="notice warning" role="alert">
            字典服务版本不一致。请先更新 System 服务，再刷新页面进行编辑或勾选导出。
          </div>
          <div v-if="current.status === 'DISABLED'" class="notice warning">
            当前类型已停用。此处仍可查看字典项，业务选项列表暂时为空。
          </div>
          <div class="toolbar">
            <LxInput
              v-model="keyword"
              aria-label="搜索字典项"
              clearable
              placeholder="搜索标签或值"
              :disabled="loadingTypes || exporting"
              @keydown.enter.prevent="!$event.isComposing && search()"
            />
            <LxSelect
              v-model="status"
              label="字典项状态"
              :options="choices"
              :disabled="loadingTypes || exporting"
            />
            <LxButton
              variant="primary"
              :loading="loading && !changed"
              :disabled="loadingTypes || exporting"
              @click="search()"
              >查询</LxButton
            >
            <LxButton variant="ghost" :disabled="loadingTypes || exporting" @click="search(true)"
              >重置</LxButton
            >
            <LxButton
              variant="secondary"
              :disabled="busy || !!error || !Number(total)"
              @click="exportCsv(false)"
              >导出查询结果</LxButton
            >
          </div>
          <div v-if="changed" class="pending">筛选条件尚未提交，列表和导出仍使用上次查询条件。</div>
          <div v-if="error" class="notice error" role="alert">
            字典项加载失败，请重试。<LxButton size="sm" @click="readItems()">重新加载</LxButton>
          </div>
          <template v-else>
            <div v-if="created && !loading" class="notice">
              新建字典项不在当前页。<LxButton size="sm" @click="showCreated">查看新建项</LxButton>
            </div>
            <div v-if="selected.length && !loading && !loadingTypes" class="batch">
              <strong>已选择 {{ selected.length }} 项</strong>
              <LxButton
                v-if="edit"
                :disabled="busy || !toEnable.length"
                size="sm"
                @click="batch('ACTIVE')"
                >批量启用</LxButton
              >
              <LxButton
                v-if="edit"
                :disabled="busy || !toDisable.length"
                size="sm"
                @click="batch('DISABLED')"
                >批量停用</LxButton
              >
              <LxButton
                v-if="canDeleteRows"
                :disabled="busy"
                size="sm"
                variant="danger"
                @click="batch('delete')"
                >批量删除</LxButton
              >
              <LxButton :disabled="busy" size="sm" @click="exportCsv(true)">导出所选范围</LxButton>
              <LxButton variant="ghost" size="sm" @click="clearSelection">取消选择</LxButton>
            </div>
            <LxDataTable
              ref="table"
              :key="current.id"
              :columns="columns"
              label="字典项列表"
              density="compact"
              :empty-text="
                Number(current.itemCount)
                  ? '没有匹配的字典项，请调整筛选条件'
                  : create
                    ? '该类型暂无字典项，可新建或导入 CSV'
                    : '该类型暂无字典项'
              "
              :row-key="(row: DictItem) => row.id"
              :rows="rows"
              :loading="loading || loadingTypes"
              :selectable="compatible"
              :inert="loading || loadingTypes"
              @selection-change="checked = $event"
              @sort-change="
                sorts = $event;
                pageNum = 1;
                readItems();
              "
            >
              <template #label="{ row }"
                ><strong class="truncated" :title="row.label">{{ row.label }}</strong></template
              >
              <template #value="{ row }"
                ><code class="truncated" :title="row.value">{{ row.value }}</code></template
              >
              <template #status="{ row }"><LxStatusTag :status="row.status" /></template>
              <template #remark="{ row }"
                ><span class="remark" :title="row.remark || ''">{{
                  row.remark || '—'
                }}</span></template
              >
              <template #actions="{ row }"
                ><div class="actions">
                  <LxButton
                    size="sm"
                    variant="ghost"
                    :disabled="busy"
                    @click="current && (editor = { kind: 'view', type: current, item: row })"
                    >详情</LxButton
                  >
                  <LxButton
                    v-if="edit"
                    size="sm"
                    variant="ghost"
                    :disabled="busy"
                    @click="current && (editor = { kind: 'item', type: current, item: row })"
                    >编辑</LxButton
                  >
                  <LxButton
                    v-if="remove && !current.systemFlag && !row.systemFlag"
                    size="sm"
                    variant="danger"
                    :disabled="busy"
                    @click="operation = { kind: 'removeItem', type: current, rows: [row] }"
                    >删除</LxButton
                  >
                </div></template
              >
            </LxDataTable>
            <LxPagination
              v-model:page="pageNum"
              v-model:size="pageSize"
              :total="total"
              :disabled="busy"
              @change="readItems()"
            />
          </template>
        </template>
        <div v-else class="state">
          <h2>没有匹配的字典类型</h2>
          <p>请调整左侧的名称、编码或状态条件。</p>
          <LxButton @click="resetTypes">显示全部类型</LxButton>
        </div>
      </section>
    </div>
    <DictEditorDialog
      v-if="editor"
      :target="editor"
      @close="editor = undefined"
      @saved="saved"
      @refresh="closeAndRefresh"
    />
    <DictConfirmDialog
      v-if="operation"
      :target="operation"
      @close="operation = undefined"
      @saved="saved"
      @refresh="closeAndRefresh"
    />
    <DictImportDialog
      v-if="importing"
      :type="importing"
      @close="importing = undefined"
      @imported="saved()"
    />
  </div>
</template>
<style lang="scss" scoped>
.dict-page {
  display: grid;
  min-width: 0;
  grid-template-columns: minmax(0, 1fr);
  gap: var(--c-s4);
  color: var(--c-ink-700);
  font-size: var(--c-text-md);
  container: dict / inline-size;
}
h2,
p {
  margin: 0;
}
h2 {
  color: var(--c-ink-900);
  font-size: var(--c-text-xl);
  font-weight: 600;
  overflow-wrap: anywhere;
}
strong {
  font-weight: 600;
}
code {
  font-family: var(--c-font-mono);
  font-size: var(--c-text-sm);
  overflow-wrap: anywhere;
}
.workspace {
  display: grid;
  grid-template-columns: clamp(220px, 20%, 280px) minmax(0, 1fr);
  border: 1px solid var(--c-line);
  border-radius: var(--c-r-md);
}
.sidebar {
  min-width: 0;
  background: var(--c-sunken);
  padding: var(--c-s4);
  border-right: 1px solid var(--c-line);
  border-radius: var(--c-r-md) 0 0 var(--c-r-md);
}
.sidebar header,
.type-heading,
.identity,
.type-actions,
.actions,
.batch,
.notice,
.toolbar {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: var(--c-s2);
}
.sidebar header {
  min-height: var(--c-h-control-sm);
  h2 {
    font-size: var(--c-text-lg);
  }
  span {
    font-size: var(--c-text-sm);
    color: var(--c-ink-500);
    font-variant-numeric: tabular-nums;
  }
  :deep(button) {
    margin-left: auto;
  }
}
.type-filters,
.type-list {
  display: grid;
  grid-template-columns: minmax(0, 1fr);
  gap: var(--c-s2);
  margin-top: var(--c-s3);
}
.type-list {
  max-height: clamp(240px, 54dvh, 610px);
  overflow: auto;
  overscroll-behavior: contain;
  gap: var(--c-s1);
}
.dict-type {
  display: flex;
  width: 100%;
  min-width: 0;
  align-items: center;
  gap: var(--c-s2);
  padding: var(--c-s3);
  cursor: pointer;
  color: var(--c-ink-700);
  background: transparent;
  text-align: left;
  border: 1px solid transparent;
  border-radius: var(--c-r-sm);
  &:hover {
    background: var(--c-hover);
  }
  &:focus-visible {
    outline: 2px solid var(--c-brand-600);
    outline-offset: -2px;
  }
  &[aria-pressed='true'] {
    background: var(--c-paper);
    border-color: var(--c-line-strong);
    box-shadow: inset 3px 0 var(--c-brand-600);
    color: var(--c-ink-900);
  }
}
.type-text {
  display: grid;
  min-width: 0;
  gap: var(--c-s1);
  flex: 1;
  strong,
  code {
    overflow: hidden;
    white-space: nowrap;
    text-overflow: ellipsis;
  }
  strong {
    font-size: var(--c-text-lg);
    font-weight: 500;
  }
  code {
    color: var(--c-ink-500);
  }
}
.counter {
  font-variant-numeric: tabular-nums;
  font-size: var(--c-text-sm);
  color: var(--c-ink-600);
}
.stopped,
.built-in {
  border-radius: var(--c-r-sm);
  font-size: var(--c-text-sm);
  padding: 2px 6px;
}
.stopped {
  color: var(--c-warning-fg);
  background: var(--c-warning-bg);
}
.built-in {
  color: var(--c-brand-700);
  background: var(--c-brand-50);
}
.main {
  min-width: 0;
  padding: var(--c-s4);
  container: items / inline-size;
}
.type-heading {
  justify-content: space-between;
  padding-bottom: var(--c-s4);
}
.identity {
  min-width: 0;
  code {
    color: var(--c-ink-500);
  }
}
.description {
  color: var(--c-ink-600);
  flex-basis: 100%;
  overflow-wrap: anywhere;
  white-space: pre-wrap;
}
.type-actions,
.actions {
  gap: var(--c-s1);
}
.actions :deep(button) {
  padding-inline: var(--c-s2);
}
.state {
  display: grid;
  min-height: 196px;
  align-content: center;
  justify-items: center;
  gap: var(--c-s3);
  text-align: center;
  color: var(--c-ink-500);
}
.toolbar,
.notice,
.batch {
  padding: var(--c-s3);
  background: var(--c-sunken);
  border-radius: var(--c-r-md);
  margin-bottom: var(--c-s3);
}
.toolbar {
  :deep(.lx-input) {
    flex: 1 1 165px;
    min-width: 0;
    max-width: 325px;
  }
  :deep(.lx-select-trigger) {
    width: 128px;
  }
  :deep(> button:last-child) {
    margin-left: auto;
  }
}
.pending {
  color: var(--c-ink-600);
  margin-bottom: var(--c-s3);
  font-size: var(--c-text-sm);
}
.notice {
  justify-content: space-between;
}
.warning {
  color: var(--c-warning-fg);
  background: var(--c-warning-bg);
}
.error {
  color: var(--c-danger-fg);
  background: var(--c-danger-bg);
}
.batch {
  color: var(--c-ink-900);
  background: var(--c-brand-50);
}
.truncated,
.compact h2,
.compact .description {
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
}
.remark {
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
  color: var(--c-ink-600);
  font-size: var(--c-text-md);
}
.main {
  :deep(.lx-data-table__table) {
    min-width: 0 !important;
    table-layout: fixed;
  }
  :deep(th),
  :deep(td) {
    padding: var(--c-s2);
    white-space: normal;
    overflow-wrap: anywhere;
  }
  :deep(.lx-data-table__selection) {
    width: 36px;
    min-width: 36px;
    text-align: center;
  }
  :deep([data-column='label']),
  :deep([data-column='value']),
  :deep([data-column='remark']) {
    width: auto !important;
    min-width: 0 !important;
  }
  :deep(.lx-pagination__jump .lx-input) {
    width: 86px;
  }
  :deep(input[type='checkbox']) {
    accent-color: var(--c-brand-600);
    width: 15px;
    height: 15px;
  }
}
@container dict (max-width:900px) {
  .workspace {
    grid-template-columns: minmax(0, 1fr);
  }
  .sidebar {
    border-right: 0;
    border-bottom: 1px solid var(--c-line);
    border-radius: var(--c-r-md) var(--c-r-md) 0 0;
    padding: var(--c-s3);
  }
  .type-filters {
    grid-template-columns: minmax(0, 1fr) minmax(108px, 28%);
    margin-top: var(--c-s2);
  }
  .type-list {
    grid-template-columns: repeat(auto-fit, minmax(min(100%, 175px), 1fr));
    max-height: 148px;
    margin-top: var(--c-s2);
  }
  .dict-type {
    padding: var(--c-s2);
  }
}
@container items (max-width:655px) {
  .toolbar {
    display: grid;
    grid-template-columns: minmax(0, 1fr) minmax(112px, 32%);
    :deep(.lx-input),
    :deep(.lx-select-trigger) {
      width: 100%;
      max-width: none;
    }
    :deep(> button:last-child) {
      margin-left: 0;
      grid-column: 1/-1;
    }
  }
  .main :deep(.lx-data-table__table),
  .main :deep(thead),
  .main :deep(tbody) {
    display: block;
  }
  .main :deep(thead tr) {
    display: flex;
    align-items: center;
    gap: var(--c-s2);
    padding: 0 var(--c-s2);
    border-bottom: 1px solid var(--c-line);
  }
  .main :deep(th) {
    display: flex;
    align-items: center;
    width: auto !important;
    min-width: 0 !important;
    justify-content: center;
    padding: 0;
    flex: 1;
    border: 0;
  }
  .main :deep(th.lx-data-table__selection) {
    flex: 0 0 22px;
  }
  .main :deep(th[data-column='actions']),
  .main :deep(th[data-column='remark']) {
    display: none;
  }
  .main :deep(tbody tr) {
    display: grid;
    grid-template-columns: 22px minmax(0, 1fr) auto;
    grid-template-areas: 'check label status' '. value rank' '. remark remark' '. actions actions';
    padding: var(--c-s3) var(--c-s2);
    column-gap: var(--c-s2);
    row-gap: var(--c-s1);
    align-items: center;
    border-bottom: 1px solid var(--c-line);
  }
  .main :deep(tbody tr:last-child) {
    border-bottom: 0;
  }
  .main :deep(td) {
    height: auto;
    min-width: 0;
    width: auto;
    border: 0;
    padding: 0;
  }
  .main :deep(td.lx-data-table__selection) {
    grid-area: check;
    min-width: 0;
    display: flex;
    justify-content: center;
    align-items: center;
  }
  .main :deep(td[data-column='label']) {
    grid-area: label;
  }
  .main :deep(td[data-column='value']) {
    grid-area: value;
    color: var(--c-ink-600);
  }
  .main :deep(td[data-column='sortNo']) {
    grid-area: rank;
    font-size: var(--c-text-sm);
    color: var(--c-ink-500);
  }
  .main :deep(td[data-column='sortNo'])::before {
    content: '排序 ';
  }
  .main :deep(td[data-column='status']) {
    grid-area: status;
    justify-self: end;
  }
  .main :deep(td[data-column='remark']) {
    grid-area: remark;
  }
  .main :deep(td[data-column='actions']) {
    grid-area: actions;
  }
  .main :deep(.lx-data-table__state) {
    grid-column: 1/-1;
  }
  .actions {
    justify-content: flex-end;
  }
  .actions :deep(button) {
    min-height: 34px;
  }
}
@container dict (max-width:540px) {
  .main {
    padding: var(--c-s3);
  }
  .type-list {
    grid-template-columns: minmax(0, 1fr) minmax(0, 1fr);
    max-height: 142px;
    grid-auto-rows: 68px;
    scroll-snap-type: y proximity;
  }
  .dict-type {
    position: relative;
    display: grid;
    grid-template-columns: minmax(0, 1fr) auto;
    grid-template-rows: auto auto;
    scroll-snap-align: start;
    gap: var(--c-s1);
  }
  .type-text {
    display: contents;
    strong {
      font-size: var(--c-text-md);
      grid-column: 1;
      grid-row: 1;
    }
    code {
      grid-column: 1/-1;
      grid-row: 2;
      font-size: var(--c-text-sm);
    }
  }
  .counter {
    font-size: var(--c-text-sm);
    grid-row: 1;
    grid-column: 2;
  }
  .stopped {
    padding: 0 var(--c-s1);
    grid-column: 2;
    grid-row: 2;
  }
  .dict-type:has(.stopped) code {
    grid-column: 1;
  }
  .type-heading {
    gap: var(--c-s2);
    padding-bottom: var(--c-s3);
  }
  .toolbar {
    padding: var(--c-s2);
  }
  .type-filters :deep(.lx-select-trigger) {
    width: 100%;
    min-width: 0;
  }
}
@container dict (max-width:360px) {
  .dict-page :deep(.lx-page-header__actions) {
    gap: var(--c-s1);
    flex-wrap: wrap;
    justify-content: flex-end;
    button:not(.is-icon) {
      padding-inline: var(--c-s2);
    }
  }
}
@container items (min-width:460px) and (max-width:655px) {
  .toolbar {
    grid-template-columns: minmax(0, 1fr) 112px auto auto auto;
  }
  .toolbar :deep(> button:last-child) {
    grid-column: auto;
  }
}
</style>
