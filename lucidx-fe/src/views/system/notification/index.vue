<script lang="ts" setup>
import { computed, onMounted, ref } from 'vue';

import { getMessages, markMessageRead } from '@/api/saas';
import { type LxColumn, LxDataTable, LxPagination } from '@/components/data';
import LxPageHeader from '@/components/patterns/LxPageHeader.vue';
import LxButton from '@/components/ui/LxButton.vue';
import LxStatusTag from '@/components/ui/LxStatusTag.vue';
import { useTable } from '@/composables/useTable';
import { toast } from '@/composables/useToast';
import type { InboxMessage } from '@/types/saas';

defineOptions({ name: 'NotificationView' });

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
    value: (row) => new Date(row.createdAt).toLocaleString('zh-CN', { hour12: false }),
    sortable: true,
    sortField: 'created_at',
  },
  { id: 'actions', header: '操作', slot: 'actions', width: 'auto' },
];

const { rows, pageNum, pageSize, total, loading, error, sorts, load, changeSort } = useTable({
  urlKey: 'notification',
  fetchData: getMessages,
});
const loadError = computed(() =>
  error.value instanceof Error ? error.value.message : error.value ? '加载消息失败，请重试' : '',
);
const updating = ref('');

async function refresh() {
  try {
    await load();
  } catch {
    // useTable 保留最新错误，模板提供重试入口。
  }
}

async function read(id: string) {
  if (updating.value) {
    return;
  }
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

onMounted(refresh);
</script>

<template>
  <section class="inbox">
    <LxPageHeader subtitle="查看发送给当前账号的站内消息。" title="消息中心">
      <template #actions>
        <LxButton :loading="loading" @click="refresh">刷新</LxButton>
      </template>
    </LxPageHeader>
    <p v-if="loadError" role="alert">{{ loadError }}</p>
    <LxDataTable
      v-else
      :columns="columns"
      :loading="loading"
      :row-key="(row: InboxMessage) => row.id"
      :rows="rows"
      empty-text="暂无站内消息"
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
          <strong>{{ row.subject }}</strong>
          <p>{{ row.body }}</p>
        </div>
      </template>
      <template #actions="{ row }">
        <LxButton
          v-if="!row.readAt"
          v-perm="'system:notification:read'"
          :disabled="!!updating"
          :loading="updating === row.id"
          size="sm"
          @click="read(row.id)"
          >标为已读</LxButton
        >
      </template>
    </LxDataTable>
    <LxPagination v-model:page="pageNum" v-model:size="pageSize" :total="total" @change="refresh" />
  </section>
</template>

<style lang="scss" scoped>
.inbox {
  display: grid;
  min-width: 0;
  gap: var(--c-s4);

  [role='alert'] {
    color: var(--c-danger-fg);
  }
}

.message {
  white-space: pre-wrap;
  overflow-wrap: anywhere;
  padding-block: var(--c-s2);

  p {
    margin: var(--c-s1) 0 0;
    color: var(--c-ink-700);
  }
}
</style>
