<script lang="ts" setup>
import { computed, onMounted, reactive, ref } from 'vue';
import { exportAudits, getAuditPage } from '@/api/audit';
import { LxDataTable, type LxColumn } from '@/components/data';
import LxFilterBar from '@/components/data/LxFilterBar.vue';
import LxPageHeader from '@/components/patterns/LxPageHeader.vue';
import LxButton from '@/components/ui/LxButton.vue';
import LxDialog from '@/components/ui/LxDialog.vue';
import LxInput from '@/components/ui/LxInput.vue';
import LxSelect from '@/components/ui/LxSelect.vue';
import LxStatusTag from '@/components/ui/LxStatusTag.vue';
import type { AuditRecord } from '@/types/audit';
import {
  EMPTY_AUDIT_FILTERS,
  buildAuditFilterParams,
  formatAuditTime,
  type AuditFilterParams,
} from './auditFilters';

defineOptions({ name: 'AuditView' });

const SOURCE_OPTIONS = [
  { value: '', label: '全部来源' },
  { value: 'SYSTEM', label: '系统业务' },
  { value: 'AUTH', label: '认证服务' },
  { value: 'BFF', label: 'BFF 会话' },
];

const OUTCOME_OPTIONS = [
  { value: '', label: '全部结果' },
  { value: 'SUCCESS', label: '成功' },
  { value: 'FAILURE', label: '失败' },
];

const METADATA_LABELS: Record<string, string> = {
  durationMs: '耗时（毫秒）',
  count: '影响数量',
  errorType: '异常类型',
  reasonCode: '原因代码',
  subjectHash: '主体摘要',
  tenantCodeHash: '租户编码摘要',
  ipHash: '地址摘要',
  uaHash: '客户端摘要',
};

const form = reactive({ ...EMPTY_AUDIT_FILTERS });
const filterError = ref('');
const exportError = ref('');
const exporting = ref(false);
const detailOpen = ref(false);
const selected = ref<AuditRecord | null>(null);

const pageSizes = [10, 20, 50, 100];
const sizeOptions = pageSizes.map((size) => ({ value: String(size), label: `每页 ${size} 条` }));
const pageSize = ref(10);
const history = ref<string[]>([]);
const pageNum = computed(() => history.value.length + 1);
const rows = ref<AuditRecord[]>([]);
const nextCursor = ref<string | null>(null);
const filters = ref<AuditFilterParams>({});
const loading = ref(false);
const error = ref('');
const hasFilters = computed(() =>
  Object.values(filters.value).some((value) => String(value ?? '').trim().length > 0),
);

const columns: LxColumn<AuditRecord>[] = [
  {
    id: 'occurredAt',
    header: '发生时间',
    width: 188,
    value: (row) => formatAuditTime(row.occurredAt),
  },
  { id: 'operation', header: '操作', key: 'operation', width: 190, mono: true },
  { id: 'outcome', header: '结果', key: 'outcome', width: 'short', slot: 'outcome' },
  { id: 'source', header: '来源', key: 'source', width: 'short' },
  {
    id: 'target',
    header: '对象',
    width: 168,
    value: (row) => (row.targetId ? `${row.targetType} #${row.targetId}` : row.targetType),
  },
  {
    id: 'actor',
    header: '操作者',
    width: 'medium',
    value: (row) => actorLabel(row),
  },
  {
    id: 'tenant',
    header: '租户',
    width: 'short',
    value: (row) => (row.tenantId === null ? '—' : String(row.tenantId)),
  },
  { id: 'actions', header: '操作', width: 'short', slot: 'actions' },
];

function actorLabel(record: AuditRecord) {
  if (record.actorKind === 'USER') {
    return `用户 #${record.actorId ?? '未知'}`;
  }
  if (record.actorKind === 'SERVICE') {
    return record.actorId ?? '服务';
  }
  return '未知主体';
}

function targetLabel(record: AuditRecord) {
  return record.targetId ? `${record.targetType} #${record.targetId}` : record.targetType;
}

async function load(params: AuditFilterParams, cursors: string[], size = pageSize.value) {
  if (loading.value) {
    return;
  }

  loading.value = true;
  error.value = '';
  try {
    const cursor = cursors.at(-1);
    const result = await getAuditPage({
      ...params,
      pageNum: cursors.length + 1,
      pageSize: size,
      ...(cursor ? { cursor } : {}),
    });

    filters.value = params;
    pageSize.value = size;
    history.value = cursors;
    rows.value = result.records;
    nextCursor.value = result.nextCursor;
  } catch (cause) {
    error.value =
      cause instanceof Error ? cause.message : '审计记录加载失败，请检查查询权限或稍后重试。';
  } finally {
    loading.value = false;
  }
}

async function search() {
  try {
    const params = buildAuditFilterParams(form);
    filterError.value = '';
    await load(params, []);
  } catch (cause) {
    filterError.value = cause instanceof Error ? cause.message : '筛选条件无效';
  }
}

async function resetSearch() {
  Object.assign(form, EMPTY_AUDIT_FILTERS);
  filterError.value = '';
  await load({}, []);
}

function reload() {
  return load(filters.value, []);
}

function changeSize(value: string) {
  const size = Number(value);
  if (pageSizes.includes(size)) {
    void load(filters.value, [], size);
  }
}

function forward() {
  if (nextCursor.value) {
    void load(filters.value, [...history.value, nextCursor.value]);
  }
}

function back() {
  if (history.value.length) {
    void load(filters.value, history.value.slice(0, -1));
  }
}

function openDetail(row: AuditRecord) {
  selected.value = row;
  detailOpen.value = true;
}

function metadataEntries(record: AuditRecord | null) {
  return Object.entries(record?.metadata ?? {}).sort(([left], [right]) =>
    left.localeCompare(right),
  );
}

async function exportVisibleAudits() {
  if (exporting.value) {
    return;
  }
  exporting.value = true;
  exportError.value = '';
  try {
    const applied = filters.value;
    const blob = await exportAudits({ ...applied, pageNum: 1, pageSize: 200 });
    const url = URL.createObjectURL(blob);
    const link = document.createElement('a');
    link.href = url;
    link.download = `audit-${new Date().toISOString().slice(0, 10)}.csv`;
    link.click();
    window.setTimeout(() => URL.revokeObjectURL(url), 1000);
  } catch (cause) {
    exportError.value =
      cause instanceof Error ? cause.message : '审计导出失败，请检查导出权限后重试';
  } finally {
    exporting.value = false;
  }
}

onMounted(reload);
</script>

<template>
  <div class="audit-page">
    <LxPageHeader
      subtitle="查询登录与高风险变更留痕。记录仅保留身份、对象主键与安全摘要，不保存业务载荷。"
      title="审计记录"
    >
      <template #actions>
        <LxButton
          v-perm="'system:audit:export'"
          :loading="exporting"
          variant="secondary"
          @click="exportVisibleAudits"
          >导出审计
        </LxButton>
      </template>
    </LxPageHeader>

    <p v-if="filterError" class="page-error" role="alert">{{ filterError }}</p>
    <p v-if="exportError" class="page-error" role="alert">{{ exportError }}</p>

    <LxFilterBar :loading="loading" @reset="resetSearch" @search="search">
      <LxInput
        v-model="form.operation"
        aria-label="操作标识"
        clearable
        placeholder="操作标识，如 system:user:create"
      />
      <LxSelect v-model="form.source" :options="SOURCE_OPTIONS" label="事件来源" />
      <LxSelect v-model="form.outcome" :options="OUTCOME_OPTIONS" label="执行结果" />
      <LxInput
        v-model="form.tenantId"
        aria-label="租户 ID"
        clearable
        placeholder="租户 ID（平台视图可选）"
      />
      <LxInput v-model="form.from" aria-label="开始时间" type="datetime-local" />
      <LxInput v-model="form.to" aria-label="结束时间" type="datetime-local" />
    </LxFilterBar>

    <div v-if="error" class="page-error" role="alert">
      <span>{{ error }}</span>
      <LxButton size="sm" variant="secondary" @click="reload">重新加载</LxButton>
    </div>

    <LxDataTable
      :columns="columns"
      :loading="loading"
      :row-key="(row: AuditRecord) => row.eventId"
      :rows="rows"
      density="compact"
      :filtered="hasFilters"
      :empty-text="hasFilters ? '没有匹配的审计记录，请调整筛选条件' : '暂无审计记录'"
      label="审计记录列表"
    >
      <template #outcome="{ row }">
        <LxStatusTag :status="row.outcome" />
      </template>
      <template #actions="{ row }">
        <LxButton size="sm" variant="ghost" @click="openDetail(row)">详情</LxButton>
      </template>
    </LxDataTable>

    <nav class="audit-pagination" aria-label="审计记录翻页">
      <LxSelect
        label="每页条数"
        :model-value="String(pageSize)"
        :options="sizeOptions"
        :disabled="loading"
        @update:model-value="changeSize"
      />
      <span aria-live="polite">第 {{ pageNum }} 页 · 本页 {{ rows.length }} 条</span>
      <LxButton size="sm" variant="ghost" :disabled="loading || pageNum === 1" @click="reload"
        >首页</LxButton
      >
      <LxButton
        size="sm"
        variant="secondary"
        aria-label="上一页"
        :disabled="loading || pageNum === 1"
        @click="back"
        >上一页</LxButton
      >
      <LxButton
        size="sm"
        variant="secondary"
        aria-label="下一页"
        :disabled="loading || !nextCursor"
        @click="forward"
        >下一页</LxButton
      >
    </nav>

    <LxDialog
      v-model:open="detailOpen"
      description="事件载荷只包含白名单字段与安全摘要。"
      title="审计详情"
      width="640px"
    >
      <div v-if="selected" class="audit-detail">
        <dl class="audit-detail__grid">
          <div>
            <dt>事件 ID</dt>
            <dd class="mono">{{ selected.eventId }}</dd>
          </div>
          <div>
            <dt>结果</dt>
            <dd>
              <LxStatusTag :status="selected.outcome" />
            </dd>
          </div>
          <div>
            <dt>发生时间</dt>
            <dd>{{ formatAuditTime(selected.occurredAt) }}</dd>
          </div>
          <div>
            <dt>接收时间</dt>
            <dd>{{ formatAuditTime(selected.receivedAt) }}</dd>
          </div>
          <div>
            <dt>来源</dt>
            <dd>{{ selected.source }}</dd>
          </div>
          <div>
            <dt>操作</dt>
            <dd class="mono">{{ selected.operation }}</dd>
          </div>
          <div>
            <dt>租户</dt>
            <dd>{{ selected.tenantId === null ? '—' : selected.tenantId }}</dd>
          </div>
          <div>
            <dt>操作者</dt>
            <dd>{{ actorLabel(selected) }}</dd>
          </div>
          <div>
            <dt>代入账号</dt>
            <dd>{{ selected.actingBy ? `用户 #${selected.actingBy}` : '—' }}</dd>
          </div>
          <div>
            <dt>对象</dt>
            <dd>{{ targetLabel(selected) }}</dd>
          </div>
          <div class="audit-detail__wide">
            <dt>链路 ID</dt>
            <dd class="mono">{{ selected.traceId ?? '—' }}</dd>
          </div>
        </dl>

        <section aria-label="安全元数据" class="audit-metadata">
          <h3>安全元数据</h3>
          <dl v-if="metadataEntries(selected).length" class="audit-metadata__list">
            <div v-for="[key, value] in metadataEntries(selected)" :key="key">
              <dt>{{ METADATA_LABELS[key] ?? key }}</dt>
              <dd class="mono">{{ value }}</dd>
            </div>
          </dl>
          <p v-else class="audit-metadata__empty">该事件没有附加安全元数据。</p>
        </section>
      </div>
    </LxDialog>
  </div>
</template>

<style lang="scss" scoped>
.audit-page {
  display: grid;
  gap: var(--c-s4);
}

.audit-pagination {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: flex-end;
  gap: var(--c-s2);
  color: var(--c-ink-500);
  font-size: var(--c-text-sm);
}

.page-error {
  display: flex;
  padding: var(--c-s3) var(--c-s4);
  align-items: center;
  justify-content: space-between;
  gap: var(--c-s3);
  border: 1px solid color-mix(in srgb, var(--c-danger-fg) 30%, var(--c-line));
  border-radius: var(--c-r-md);
  background: var(--c-danger-bg);
  color: var(--c-danger-fg);
  font-size: var(--c-text-md);
}

.audit-detail {
  display: grid;
  gap: var(--c-s4);

  &__grid {
    display: grid;
    margin: 0;
    grid-template-columns: repeat(2, minmax(0, 1fr));
    gap: var(--c-s3) var(--c-s4);

    > div {
      min-width: 0;
    }

    dt {
      margin: 0 0 var(--c-s1);
      color: var(--c-ink-500);
      font-size: var(--c-text-sm);
    }

    dd {
      margin: 0;
      overflow-wrap: anywhere;
      color: var(--c-ink-900);
      font-size: var(--c-text-md);
      font-variant-numeric: tabular-nums;
    }
  }

  &__wide {
    grid-column: 1 / -1;
  }
}

.audit-metadata {
  padding: var(--c-s3) var(--c-s4);
  border: 1px solid var(--c-line);
  border-radius: var(--c-r-md);
  background: var(--c-sunken);

  h3 {
    margin: 0 0 var(--c-s2);
    color: var(--c-ink-700);
    font-size: var(--c-text-md);
    font-weight: 600;
  }

  &__list {
    display: grid;
    margin: 0;
    gap: var(--c-s2);

    > div {
      display: grid;
      grid-template-columns: 112px minmax(0, 1fr);
      align-items: baseline;
      gap: var(--c-s3);
    }

    dt {
      color: var(--c-ink-500);
      font-size: var(--c-text-sm);
    }

    dd {
      margin: 0;
      overflow-wrap: anywhere;
      color: var(--c-ink-700);
      font-size: var(--c-text-sm);
    }
  }

  &__empty {
    margin: 0;
    color: var(--c-ink-500);
    font-size: var(--c-text-sm);
  }
}

.mono {
  font-family: var(--c-font-mono);
}

@media (max-width: 640px) {
  .audit-page :deep(.lx-data-table__table),
  .audit-page :deep(thead),
  .audit-page :deep(tbody) {
    display: block;
  }

  .audit-page :deep(.lx-data-table__table) {
    width: 100%;
    min-width: 0 !important;
  }

  .audit-page :deep(thead) {
    display: none;
  }

  .audit-page :deep(tbody tr) {
    display: grid;
    grid-template-columns: minmax(0, 1fr) auto;
    grid-template-areas:
      'occurred outcome'
      'operation operation'
      'target actor'
      'source tenant'
      'actions actions';
    gap: var(--c-s2);
    padding: var(--c-s3);
    border-bottom: 1px solid var(--c-line);
  }

  .audit-page :deep(tbody td) {
    display: block;
    width: auto !important;
    min-width: 0 !important;
    height: auto;
    padding: 0;
    border: 0;
    white-space: normal;
    overflow-wrap: anywhere;
  }

  .audit-page :deep(tbody td[data-column='occurredAt']::before) {
    content: '发生时间';
  }
  .audit-page :deep(tbody td[data-column='operation']::before) {
    content: '操作';
  }
  .audit-page :deep(tbody td[data-column='source']::before) {
    content: '来源';
  }
  .audit-page :deep(tbody td[data-column='target']::before) {
    content: '对象';
  }
  .audit-page :deep(tbody td[data-column='actor']::before) {
    content: '操作者';
  }
  .audit-page :deep(tbody td[data-column='tenant']::before) {
    content: '租户';
  }
  .audit-page :deep(tbody td[data-column]::before) {
    display: block;
    margin-bottom: var(--c-s1);
    color: var(--c-ink-500);
    font-size: var(--c-text-xs);
  }

  .audit-page :deep(tbody td[data-column='occurredAt']) {
    grid-area: occurred;
    color: var(--c-ink-500);
  }
  .audit-page :deep(tbody td[data-column='operation']) {
    grid-area: operation;
    font-family: var(--c-font-mono);
  }
  .audit-page :deep(tbody td[data-column='outcome']) {
    grid-area: outcome;
    justify-self: end;
  }
  .audit-page :deep(tbody td[data-column='source']) {
    grid-area: source;
  }
  .audit-page :deep(tbody td[data-column='target']) {
    grid-area: target;
  }
  .audit-page :deep(tbody td[data-column='actor']) {
    grid-area: actor;
    justify-self: end;
  }
  .audit-page :deep(tbody td[data-column='tenant']) {
    grid-area: tenant;
  }
  .audit-page :deep(tbody td[data-column='actions']) {
    grid-area: actions;
    border-top: 1px solid var(--c-line);
    padding-top: var(--c-s2);
  }
  .audit-page :deep(tbody td[data-column='actions']::before) {
    display: none;
  }
  .audit-page :deep(tbody td[data-column='actions'] > *) {
    justify-content: flex-end;
  }

  .audit-page :deep(.lx-pagination) {
    justify-content: flex-start;
  }

  .audit-detail__grid {
    grid-template-columns: minmax(0, 1fr);
  }

  .audit-metadata__list > div {
    grid-template-columns: minmax(0, 1fr);
    gap: var(--c-s1);
  }
}
</style>
