<script lang="ts" setup>
import { computed, onMounted, ref, watch } from 'vue';
import { getInboxSummary, getMessages, markAllMessagesRead, markMessageRead } from '@/api/saas';
import { type LxColumn, LxDataTable, LxPagination } from '@/components/data';
import LxFilterBar from '@/components/data/LxFilterBar.vue';
import LxPageHeader from '@/components/patterns/LxPageHeader.vue';
import LxButton from '@/components/ui/LxButton.vue';
import LxInput from '@/components/ui/LxInput.vue';
import LxSelect from '@/components/ui/LxSelect.vue';
import LxStatusTag from '@/components/ui/LxStatusTag.vue';
import { useTable } from '@/composables/useTable';
import { toast } from '@/composables/useToast';
import type { InboxMessage, InboxSummary } from '@/types/saas';
import NotificationPreferencesDialog from './NotificationPreferencesDialog.vue';

defineOptions({ name: 'NotificationView' });

const CHANNEL_LABELS = { IN_APP: '站内信', SMTP: '邮件', WEBHOOK: 'Webhook' } as const;
const READ_ALL_BATCH_SIZE = 1000;
const MAX_READ_ALL_BATCHES = 100;
const READ_OPTIONS = [
  { value: 'ALL', label: '全部状态' },
  { value: 'UNREAD', label: '仅未读' },
  { value: 'READ', label: '仅已读' },
];
const columns: LxColumn<InboxMessage>[] = [
  {
    id: 'status',
    header: '状态',
    slot: 'status',
    width: 'short',
    sortable: true,
    sortField: 'read_at',
  },
  {
    id: 'content',
    header: '站内消息',
    slot: 'content',
    width: 'flex',
    sortable: true,
    sortField: 'subject',
  },
  {
    id: 'time',
    header: '收件时间',
    width: 'long',
    value: (row) => formatTime(row.createdAt),
    sortable: true,
    sortField: 'created_at',
  },
  { id: 'actions', header: '操作', slot: 'actions', width: 'auto' },
];

const {
  rows,
  pageNum,
  pageSize,
  total,
  loading,
  error,
  filters,
  sorts,
  load,
  applyFilters,
  changeSort,
} = useTable<InboxMessage>({ urlKey: 'notification', fetchData: getMessages });
const keyword = ref(String(filters.value.keyword ?? ''));
const notificationType = ref(String(filters.value.notificationType ?? ''));
const readStatus = ref(String(filters.value.readStatus ?? 'ALL'));
const summary = ref<InboxSummary>({ unreadCount: 0, availableTypes: [], channelStatuses: [] });
const summaryLoading = ref(false);
const summaryError = ref('');
const updating = ref('');
const batchReading = ref(false);
const preferenceOpen = ref(false);

watch(
  filters,
  (current) => {
    keyword.value = String(current.keyword ?? '');
    notificationType.value = String(current.notificationType ?? '');
    readStatus.value = String(current.readStatus ?? 'ALL');
  },
  { deep: true },
);

const loadError = computed(() =>
  error.value instanceof Error ? error.value.message : error.value ? '加载消息失败，请重试' : '',
);
const busy = computed(() => !!updating.value || batchReading.value);
const hasFilters = computed(() =>
  Boolean(
    String(filters.value.keyword ?? '').trim() ||
    String(filters.value.notificationType ?? '').trim() ||
    (String(filters.value.readStatus ?? 'ALL') !== 'ALL' &&
      String(filters.value.readStatus ?? '').trim()),
  ),
);
const emptyText = computed(() =>
  hasFilters.value ? '没有匹配的站内消息，请调整筛选条件' : '暂无站内消息',
);
const typeOptions = computed(() => [
  { value: '', label: '全部类型' },
  ...summary.value.availableTypes.map((type) => ({ value: type, label: type })),
]);

async function loadSummary() {
  summaryLoading.value = true;
  summaryError.value = '';
  try {
    summary.value = await getInboxSummary();
  } catch (cause) {
    summaryError.value =
      cause instanceof Error ? cause.message : '通知摘要加载失败，请检查权限或稍后重试';
  } finally {
    summaryLoading.value = false;
  }
}

async function refresh() {
  await Promise.all([load().catch(() => undefined), loadSummary()]);
}

async function search(reset = false) {
  if (reset) {
    keyword.value = '';
    notificationType.value = '';
    readStatus.value = 'ALL';
  }
  const nextKeyword = keyword.value.trim();
  const nextType = notificationType.value.trim();
  const nextReadStatus = readStatus.value === 'ALL' ? '' : readStatus.value;
  try {
    await applyFilters({
      ...(nextKeyword ? { keyword: nextKeyword } : {}),
      ...(nextType ? { notificationType: nextType } : {}),
      ...(nextReadStatus ? { readStatus: nextReadStatus } : {}),
    });
  } catch {
    // useTable 保留最近一次已提交条件和错误，模板提供重试入口。
  }
}

async function read(id: string) {
  if (busy.value) return;
  updating.value = id;
  try {
    await markMessageRead(id);
    await refresh();
  } catch (cause) {
    toast(cause instanceof Error ? cause.message : '更新失败，请重试', { type: 'error' });
  } finally {
    updating.value = '';
  }
}

async function readAll() {
  if (busy.value || summary.value.unreadCount === 0) return;
  batchReading.value = true;
  try {
    let total = 0;
    for (let batch = 0; batch < MAX_READ_ALL_BATCHES; batch++) {
      const updated = await markAllMessagesRead();
      total += updated;
      if (updated < READ_ALL_BATCH_SIZE) {
        await refresh();
        toast(total ? `已标记 ${total} 条消息为已读` : '没有需要标记的消息', {
          type: 'success',
        });
        return;
      }
    }
    await refresh();
    toast(`已标记 ${total} 条消息，仍有较多未读消息，请稍后再次处理`, { type: 'error' });
  } catch (cause) {
    toast(cause instanceof Error ? cause.message : '批量更新失败，请重试', { type: 'error' });
  } finally {
    batchReading.value = false;
  }
}

function formatTime(value: string) {
  return new Date(value).toLocaleString('zh-CN', { hour12: false });
}

function channelLabel(channel: keyof typeof CHANNEL_LABELS) {
  return CHANNEL_LABELS[channel];
}

onMounted(refresh);
</script>

<template>
  <section class="inbox">
    <LxPageHeader subtitle="查看当前账号通知、未读状态与各渠道投递情况。" title="消息中心">
      <template #actions>
        <LxButton :loading="loading || summaryLoading" @click="refresh">刷新</LxButton>
        <LxButton v-perm="'system:notification:read'" @click="preferenceOpen = true">
          通知偏好
        </LxButton>
        <LxButton
          v-perm="'system:notification:read'"
          :disabled="busy || summary.unreadCount === 0"
          :loading="batchReading"
          @click="readAll"
          >全部标为已读</LxButton
        >
      </template>
    </LxPageHeader>

    <section v-if="!summaryError" aria-label="通知概览" class="inbox-summary">
      <span aria-label="未读消息数" class="unread-badge" role="status" aria-live="polite">
        未读 {{ summary.unreadCount }}
      </span>
      <span>通知类型 {{ summary.availableTypes.length }} 种</span>
    </section>
    <div v-else class="page-error" role="alert">
      <span>{{ summaryError }}</span>
      <LxButton size="sm" variant="secondary" @click="loadSummary">重试摘要</LxButton>
    </div>

    <section
      v-if="!summaryError && summary.channelStatuses.length"
      aria-label="通知渠道状态"
      class="channel-status"
    >
      <h2>渠道状态</h2>
      <ul>
        <li v-for="status in summary.channelStatuses" :key="status.channel">
          <strong>{{ channelLabel(status.channel) }}</strong>
          <p>
            待发送 {{ status.ready }} · 投递中 {{ status.sending }} · 已送达
            {{ status.delivered }} · 死信 {{ status.dead }}
          </p>
        </li>
      </ul>
    </section>

    <LxFilterBar :loading="loading" @reset="search(true)" @search="search()">
      <LxInput
        v-model="keyword"
        aria-label="消息关键字"
        clearable
        maxlength="128"
        placeholder="搜索主题或正文"
      />
      <LxSelect v-model="notificationType" :options="typeOptions" label="消息类型" />
      <LxSelect v-model="readStatus" :options="READ_OPTIONS" label="阅读状态" />
    </LxFilterBar>

    <div v-if="loadError" class="page-error" role="alert">
      <span>{{ loadError }}</span>
      <LxButton size="sm" variant="secondary" @click="refresh">重新加载</LxButton>
    </div>
    <template v-else>
      <LxDataTable
        :columns="columns"
        :loading="loading"
        :row-key="(row: InboxMessage) => row.id"
        :rows="rows"
        :filtered="hasFilters"
        :empty-text="emptyText"
        label="收件箱"
        :sorts="sorts"
        scroll-memory-key="notification"
        @sort-change="changeSort"
      >
        <template #status="{ row }">
          <LxStatusTag
            :label="row.readAt ? '已读' : '未读'"
            :status="row.readAt ? 'READ' : 'PENDING'"
          />
        </template>
        <template #content="{ row }">
          <div class="message">
            <div class="message__title">
              <strong>{{ row.subject }}</strong>
              <code>{{ row.notificationType }}</code>
            </div>
            <p>{{ row.body }}</p>
          </div>
        </template>
        <template #actions="{ row }">
          <LxButton
            v-if="!row.readAt"
            v-perm="'system:notification:read'"
            :disabled="busy"
            :loading="updating === row.id"
            size="sm"
            @click="read(row.id)"
            >标为已读</LxButton
          >
        </template>
      </LxDataTable>
      <LxPagination
        v-if="Number(total) > 0"
        v-model:page="pageNum"
        v-model:size="pageSize"
        :total="total"
        @change="refresh"
      />
    </template>

    <NotificationPreferencesDialog v-model:open="preferenceOpen" :types="summary.availableTypes" />
  </section>
</template>

<style lang="scss" scoped>
.inbox {
  display: grid;
  min-width: 0;
  gap: var(--c-s4);
}

.inbox-summary {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: var(--c-s3);
  color: var(--c-ink-600);
  font-size: var(--c-text-md);
}

.unread-badge {
  display: inline-flex;
  min-height: var(--c-h-control-sm);
  padding: var(--c-s1) var(--c-s3);
  align-items: center;
  border-radius: var(--c-r-pill);
  background: var(--c-brand-50);
  color: var(--c-brand-700);
  font-weight: 600;
  font-variant-numeric: tabular-nums;
}

.channel-status {
  padding: var(--c-s4);
  border: 1px solid var(--c-line);
  border-radius: var(--c-r-md);
  background: var(--c-sunken);

  h2 {
    margin: 0 0 var(--c-s3);
    color: var(--c-ink-900);
    font-size: var(--c-text-md);
    font-weight: 600;
  }

  ul {
    display: grid;
    margin: 0;
    padding: 0;
    grid-template-columns: repeat(3, minmax(0, 1fr));
    gap: var(--c-s3);
    list-style: none;
  }

  li {
    min-width: 0;
    padding: var(--c-s3);
    border: 1px solid var(--c-line);
    border-radius: var(--c-r-sm);
    background: var(--c-paper);
  }

  strong {
    color: var(--c-ink-900);
    font-size: var(--c-text-md);
  }

  p {
    margin: var(--c-s1) 0 0;
    color: var(--c-ink-600);
    font-size: var(--c-text-sm);
    line-height: var(--c-lh-snug);
  }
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
}

.message {
  min-width: 0;
  padding-block: var(--c-s2);
  white-space: pre-wrap;
  overflow-wrap: anywhere;

  &__title {
    display: flex;
    flex-wrap: wrap;
    align-items: center;
    gap: var(--c-s2);
  }

  code {
    color: var(--c-ink-500);
    font-family: var(--c-font-mono);
    font-size: var(--c-text-xs);
  }

  p {
    margin: var(--c-s1) 0 0;
    color: var(--c-ink-700);
  }
}

@media (max-width: 767px) {
  .channel-status ul {
    grid-template-columns: minmax(0, 1fr);
  }

  .page-error {
    align-items: flex-start;
    flex-direction: column;
  }
}
</style>
