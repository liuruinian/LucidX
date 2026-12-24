<!-- lucidx-codegen:v1 system:asset -->
<script lang="ts" setup>
import { computed, onMounted, ref } from 'vue';
import { deleteAsset, getAssetPage } from '@/api/asset';
import { type LxColumn, LxDataTable, LxPagination } from '@/components/data';
import LxPageHeader from '@/components/patterns/LxPageHeader.vue';
import LxButton from '@/components/ui/LxButton.vue';
import LxDialog from '@/components/ui/LxDialog.vue';
import { useTable } from '@/composables/useTable';
import type { Asset } from '@/types/asset';
import AssetFilter from './AssetFilter.vue';
import AssetForm from './AssetForm.vue';
import AssetTools from './AssetTools.vue';

defineOptions({ name: 'AssetView' });

const columns: LxColumn<Asset>[] = [
  { id: 'code', header: '资产编号', key: 'code', mono: true, sortable: true },
  { id: 'name', header: '资产名称', key: 'name', sortable: true },
  { id: 'quantity', header: '数量', key: 'quantity', sortable: true },
  {
    id: 'enabled',
    header: '启用',
    value: (row) => (row.enabled ? '是' : '否'),
    sortable: true,
  },
  { id: 'email', header: '联系邮箱', key: 'email', sortable: true },
  { id: 'actions', header: '操作', width: 'auto', slot: 'actions' },
];

const table = useTable<Asset>({ urlKey: 'asset', fetchData: getAssetPage });
const hasFilters = computed(() => String(table.filters.value.code ?? '').trim().length > 0);
const editing = ref<Asset>();
const formOpen = ref(false);
const removing = ref<Asset>();
const deleting = ref(false);
const deleteError = ref('');
const loadError = computed(() =>
  table.error.value instanceof Error
    ? table.error.value.message
    : table.error.value
      ? '加载失败，请重试'
      : '',
);

async function refresh() {
  try {
    await table.load();
  } catch {
    // useTable 保留最新错误，模板提供重试入口。
  }
}

function search(code: string) {
  table.filters.value = { code };
  table.pageNum.value = 1;
  return refresh();
}

function edit(row?: Asset) {
  editing.value = row;
  formOpen.value = true;
}

function confirmDelete(row: Asset) {
  deleteError.value = '';
  removing.value = row;
}

async function remove() {
  if (!removing.value || deleting.value) {
    return;
  }
  deleting.value = true;
  try {
    await deleteAsset(removing.value.id);
    removing.value = undefined;
    if (table.rows.value.length === 1 && table.pageNum.value > 1) {
      table.pageNum.value -= 1;
    }
    await refresh();
  } catch (cause) {
    deleteError.value = cause instanceof Error ? cause.message : '删除失败，请重试';
  } finally {
    deleting.value = false;
  }
}

onMounted(refresh);
</script>

<template>
  <section class="records">
    <LxPageHeader subtitle="按编号查找和维护当前可见的资产。" title="资产管理">
      <template #actions>
        <AssetTools :loading="table.loading.value" @refresh="refresh" />
        <LxButton v-perm="'system:asset:create'" variant="primary" @click="edit()">
          新建资产
        </LxButton>
      </template>
    </LxPageHeader>
    <AssetFilter
      :code="String(table.filters.value.code ?? '')"
      :loading="table.loading.value"
      @search="search"
    />
    <p v-if="loadError" role="alert">{{ loadError }}</p>
    <LxDataTable
      v-else
      :columns="columns"
      :loading="table.loading.value"
      :row-key="(row: Asset) => row.id"
      :rows="table.rows.value"
      :filtered="hasFilters"
      :empty-text="hasFilters ? '没有匹配的资产' : '暂无资产'"
      label="资产列表"
      :sorts="table.sorts.value"
      scroll-memory-key="asset"
      @sort-change="table.changeSort"
    >
      <template #actions="{ row }">
        <div class="actions">
          <LxButton v-perm="'system:asset:update'" size="sm" variant="ghost" @click="edit(row)">
            编辑
          </LxButton>
          <LxButton
            v-perm="'system:asset:delete'"
            size="sm"
            variant="danger"
            @click="confirmDelete(row)"
          >
            删除
          </LxButton>
        </div>
      </template>
    </LxDataTable>
    <LxPagination
      v-model:page="table.pageNum.value"
      v-model:size="table.pageSize.value"
      :total="table.total.value"
      @change="refresh"
    />
    <AssetForm v-if="formOpen" v-model:open="formOpen" :row="editing" @saved="refresh" />
    <LxDialog
      :dismissible="!deleting"
      :open="!!removing"
      title="删除资产"
      @update:open="!$event && (removing = undefined)"
    >
      <p>确认删除资产「{{ removing?.code }}」？删除后无法撤销。</p>
      <p v-if="deleteError" role="alert">{{ deleteError }}</p>
      <template #footer>
        <LxButton :disabled="deleting" variant="ghost" @click="removing = undefined">
          取消
        </LxButton>
        <LxButton :loading="deleting" variant="danger" @click="remove">确认删除</LxButton>
      </template>
    </LxDialog>
  </section>
</template>

<style lang="scss" scoped>
.records {
  display: grid;
  min-width: 0;
  gap: var(--c-s4);
}

.actions {
  display: flex;
  gap: var(--c-s2);
}

[role='alert'] {
  color: var(--c-danger-fg);
  background: var(--c-danger-bg);
  padding: var(--c-s3);
  border-radius: var(--c-r-sm);
}
</style>
