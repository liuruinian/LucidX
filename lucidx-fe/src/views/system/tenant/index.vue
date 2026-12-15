<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue';
import {
  changeTenantStatus,
  createTenant,
  deleteTenant,
  getTenantPage,
  updateTenant,
} from '@/api/tenant';
import LxButton from '@/components/ui/LxButton.vue';
import LxDialog from '@/components/ui/LxDialog.vue';
import LxInput from '@/components/ui/LxInput.vue';
import LxInputNumber from '@/components/ui/LxInputNumber.vue';
import LxSelect from '@/components/ui/LxSelect.vue';
import LxStatusTag from '@/components/ui/LxStatusTag.vue';
import { LxDataTable, type LxColumn } from '@/components/data';
import LxFilterBar from '@/components/data/LxFilterBar.vue';
import LxPagination from '@/components/data/LxPagination.vue';
import LxPageHeader from '@/components/patterns/LxPageHeader.vue';
import { useTable } from '@/composables/useTable';
import type { Tenant } from '@/types/system';

defineOptions({ name: 'TenantView' });

const { rows, total, loading, pageNum, pageSize, load, applyFilters, changeSort } =
  useTable<Tenant>({ fetchData: getTenantPage });

const keyword = ref('');
const status = ref('');
const dialogOpen = ref(false);
const saving = ref(false);
const editingId = ref<string | null>(null);

function emptyForm() {
  return {
    tenantCode: '',
    tenantName: '',
    tenantType: 'ENTERPRISE',
    isolationMode: 'ROW',
    schemaName: '',
    dsKey: '',
    expireAt: '',
    maxUsers: null as number | null,
  };
}

const form = reactive(emptyForm());

const columns: LxColumn<Tenant>[] = [
  { id: 'tenantCode', header: '租户编码', key: 'tenantCode', width: 'medium' },
  { id: 'tenantName', header: '租户名称', key: 'tenantName', width: 'medium' },
  { id: 'tenantType', header: '类型', key: 'tenantType', width: 'short', slot: 'tenantType' },
  { id: 'isolationMode', header: '隔离模式', key: 'isolationMode', width: 'short' },
  { id: 'status', header: '状态', key: 'status', width: 'short', slot: 'status' },
  { id: 'maxUsers', header: '人数上限', key: 'maxUsers', width: 'short', align: 'right' },
  {
    id: 'sessionVersion',
    header: '会话版本',
    key: 'sessionVersion',
    width: 'short',
    align: 'right',
  },
  { id: 'actions', header: '操作', width: 'wide', slot: 'actions' },
];

function openCreate() {
  editingId.value = null;
  Object.assign(form, emptyForm());
  dialogOpen.value = true;
}

function openEdit(row: Tenant) {
  editingId.value = row.id;
  Object.assign(form, {
    tenantCode: row.tenantCode,
    tenantName: row.tenantName,
    tenantType: row.tenantType,
    isolationMode: row.isolationMode,
    schemaName: row.schemaName ?? '',
    dsKey: row.dsKey ?? '',
    expireAt: row.expireAt ?? '',
    maxUsers: row.maxUsers ?? null,
  });
  dialogOpen.value = true;
}

async function save() {
  saving.value = true;
  try {
    if (editingId.value) {
      await updateTenant({
        id: editingId.value,
        tenantName: form.tenantName,
        expireAt: form.expireAt || undefined,
        maxUsers: form.maxUsers ?? undefined,
      });
    } else {
      await createTenant({
        tenantCode: form.tenantCode,
        tenantName: form.tenantName,
        tenantType: form.tenantType,
        isolationMode: form.isolationMode,
        schemaName: form.schemaName || undefined,
        dsKey: form.dsKey || undefined,
        expireAt: form.expireAt || undefined,
        maxUsers: form.maxUsers ?? undefined,
      });
    }
    dialogOpen.value = false;
    await load();
  } finally {
    saving.value = false;
  }
}

async function toggleStatus(row: Tenant) {
  await changeTenantStatus(row.id, row.status === 'ACTIVE' ? 'DISABLED' : 'ACTIVE');
  await load();
}

async function remove(row: Tenant) {
  if (!window.confirm(`确认删除租户「${row.tenantName}」？`)) return;
  await deleteTenant(row.id);
  await load();
}

onMounted(load);
</script>

<template>
  <div class="tenant-page">
    <LxPageHeader title="租户管理" subtitle="维护租户身份、隔离模式与启停状态。">
      <template #actions>
        <LxButton v-perm="'system:tenant:create'" variant="primary" @click="openCreate"
          >新建租户</LxButton
        >
      </template>
    </LxPageHeader>

    <LxFilterBar
      @search="applyFilters({ keyword: keyword, status: status })"
      @reset="
        keyword = '';
        status = '';
        applyFilters({});
      "
    >
      <LxInput v-model="keyword" placeholder="租户编码或名称" aria-label="租户关键字" />
      <LxSelect
        v-model="status"
        label="租户状态"
        :options="[
          { value: '', label: '全部' },
          { value: 'ACTIVE', label: '启用' },
          { value: 'DISABLED', label: '停用' },
        ]"
      />
    </LxFilterBar>

    <LxDataTable
      :rows="rows"
      :columns="columns"
      :row-key="(row: Tenant) => row.id"
      :loading="loading"
      label="租户列表"
      @sort-change="changeSort"
    >
      <template #tenantType="{ row }">
        <span class="type-tag">{{ row.tenantType === 'PLATFORM' ? '平台' : '企业' }}</span>
      </template>
      <template #status="{ row }">
        <LxStatusTag :status="row.status" />
      </template>
      <template #actions="{ row }">
        <div class="table-actions">
          <LxButton v-perm="'system:tenant:update'" size="sm" variant="ghost" @click="openEdit(row)"
            >编辑</LxButton
          >
          <LxButton
            v-perm="'system:tenant:update'"
            size="sm"
            variant="ghost"
            @click="toggleStatus(row)"
          >
            {{ row.status === 'ACTIVE' ? '停用' : '启用' }}
          </LxButton>
          <LxButton v-perm="'system:tenant:delete'" size="sm" variant="danger" @click="remove(row)"
            >删除</LxButton
          >
        </div>
      </template>
    </LxDataTable>
    <LxPagination v-model:page="pageNum" v-model:size="pageSize" :total="total" @change="load" />

    <LxDialog v-model:open="dialogOpen" :title="editingId ? '编辑租户' : '新建租户'" width="620px">
      <form class="form-grid" @submit.prevent="save">
        <label>租户编码<LxInput v-model="form.tenantCode" :disabled="!!editingId" /></label>
        <label>租户名称<LxInput v-model="form.tenantName" /></label>
        <label
          >租户类型<LxSelect
            v-model="form.tenantType"
            label="租户类型"
            :options="[
              { value: 'ENTERPRISE', label: '企业租户' },
              { value: 'PLATFORM', label: '平台租户' },
            ]"
            :disabled="!!editingId"
        /></label>
        <label
          >隔离模式<LxSelect
            v-model="form.isolationMode"
            label="隔离模式"
            :options="[
              { value: 'ROW', label: 'ROW' },
              { value: 'SCHEMA', label: 'SCHEMA' },
              { value: 'DATASOURCE', label: 'DATASOURCE' },
            ]"
            :disabled="!!editingId"
        /></label>
        <label>Schema<LxInput v-model="form.schemaName" :disabled="!!editingId" /></label>
        <label>数据源 Key<LxInput v-model="form.dsKey" :disabled="!!editingId" /></label>
        <label
          >到期时间<LxInput v-model="form.expireAt" placeholder="ISO OffsetDateTime，可留空"
        /></label>
        <label>人数上限<LxInputNumber v-model="form.maxUsers" :min="1" /></label>
      </form>
      <template #footer>
        <LxButton variant="ghost" @click="dialogOpen = false">取消</LxButton>
        <LxButton variant="primary" :loading="saving" @click="save">保存</LxButton>
      </template>
    </LxDialog>
  </div>
</template>

<style scoped lang="scss">
.tenant-page {
  display: grid;
  gap: var(--c-s4);
}

.type-tag {
  display: inline-flex;
  height: 22px;
  padding: 0 7px;
  align-items: center;
  border-radius: 4px;
  background: var(--c-sunken);
  color: var(--c-ink-600);
  font-size: var(--c-text-sm);
}

.table-actions {
  display: flex;
  gap: var(--c-s1);
}

.form-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: var(--c-s4);
}

.form-grid label {
  display: grid;
  gap: var(--c-s2);
  color: var(--c-ink-700);
  font-size: var(--c-text-sm);
}

@media (max-width: 767px) {
  .form-grid {
    grid-template-columns: minmax(0, 1fr);
  }
}
</style>
