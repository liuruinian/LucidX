<script lang="ts" setup>
import { computed, onMounted, reactive, ref } from 'vue';
import { useRouter } from 'vue-router';
import {
  changeTenantStatus,
  createTenant,
  deleteTenant,
  getTenantPage,
  updateTenant,
} from '@/api/tenant';
import LxButton from '@/components/ui/LxButton.vue';
import LxDatePicker from '@/components/ui/LxDatePicker.vue';
import LxDialog from '@/components/ui/LxDialog.vue';
import LxInput from '@/components/ui/LxInput.vue';
import LxInputNumber from '@/components/ui/LxInputNumber.vue';
import LxSelect from '@/components/ui/LxSelect.vue';
import LxStatusTag from '@/components/ui/LxStatusTag.vue';
import { LxDataTable, type LxColumn } from '@/components/data';
import LxFilterBar from '@/components/data/LxFilterBar.vue';
import LxPagination from '@/components/data/LxPagination.vue';
import LxPageHeader from '@/components/patterns/LxPageHeader.vue';
import { toast } from '@/composables/useToast';
import { useTable } from '@/composables/useTable';
import { useAuthStore } from '@/stores/auth';
import type { Tenant } from '@/types/system';
import ProvisionTenantDialog from './components/ProvisionTenantDialog.vue';
import TenantPackageDialog from './components/TenantPackageDialog.vue';

defineOptions({ name: 'TenantView' });

const router = useRouter();
const auth = useAuthStore();
const provisionOpen = ref(false);
const { rows, total, loading, error, pageNum, pageSize, load, applyFilters, changeSort } =
  useTable<Tenant>({ fetchData: getTenantPage });

const keyword = ref('');
const status = ref('');
const dialogOpen = ref(false);
const saving = ref(false);
const editingId = ref<string | null>(null);
const formError = ref('');

const packageDialogOpen = ref(false);
const packageTenant = ref<Tenant | null>(null);

const canProvision = computed(() => {
  const isPlatformAdmin = auth.roles.some((role) => /^(?:ROLE_)?ADMIN$/i.test(role));
  return (
    auth.profile?.tenantCode === 'platform' &&
    !isPlatformAdmin &&
    !auth.actingTenantCode &&
    auth.hasPermission('system:tenant:create') &&
    auth.hasPermission('system:tenant:assign-package')
  );
});

function emptyForm() {
  return {
    tenantCode: '',
    tenantName: '',
    tenantType: 'ENTERPRISE',
    contactPerson: '',
    contactPhone: '',
    boundDomain: '',
    maxUsers: null as number | null,
    expireDate: '',
  };
}

const form = reactive(emptyForm());

const columns: LxColumn<Tenant>[] = [
  { id: 'tenantCode', header: '租户编码', key: 'tenantCode', width: 'medium' },
  { id: 'tenantName', header: '租户名称', key: 'tenantName', width: 'medium', slot: 'tenantName' },
  {
    id: 'contactPerson',
    header: '联系人',
    key: 'contactPerson',
    width: 'short',
    value: (row) => row.contactPerson || '—',
  },
  {
    id: 'contactPhone',
    header: '联系电话',
    key: 'contactPhone',
    width: 'medium',
    value: (row) => row.contactPhone || '—',
  },
  { id: 'maxUsers', header: '账号额度', key: 'maxUsers', width: 'short', slot: 'quota' },
  { id: 'expireAt', header: '过期时间', key: 'expireAt', width: 'medium', slot: 'expireAt' },
  {
    id: 'boundDomain',
    header: '绑定域名',
    key: 'boundDomain',
    width: 'medium',
    value: (row) => row.boundDomain || '—',
  },
  { id: 'packageName', header: '产品包', key: 'packageName', width: 'medium', slot: 'package' },
  { id: 'status', header: '状态', key: 'status', width: 'short', slot: 'status' },
  { id: 'actions', header: '操作', width: 'wide', slot: 'actions' },
];

function toExpireAt(date: string): string | undefined {
  return date ? `${date}T23:59:59+08:00` : undefined;
}

function toDate(value?: string | null): string {
  return value ? value.slice(0, 10) : '';
}

function formatQuota(value?: number | null): string {
  return value == null ? '不限制' : String(value);
}

function formatExpire(value?: string | null): string {
  return value ? toDate(value) : '不限制';
}

function openCreate() {
  editingId.value = null;
  Object.assign(form, emptyForm());
  formError.value = '';
  dialogOpen.value = true;
}

function openEdit(row: Tenant) {
  editingId.value = row.id;
  Object.assign(form, {
    tenantCode: row.tenantCode,
    tenantName: row.tenantName,
    tenantType: row.tenantType,
    contactPerson: row.contactPerson ?? '',
    contactPhone: row.contactPhone ?? '',
    boundDomain: row.boundDomain ?? '',
    maxUsers: row.maxUsers ?? null,
    expireDate: toDate(row.expireAt),
  });
  formError.value = '';
  dialogOpen.value = true;
}

function validateForm(): string {
  if (!editingId.value) {
    if (!form.tenantCode.trim()) return '请填写租户编码';
    if (!/^[a-z][a-z0-9_-]{1,63}$/.test(form.tenantCode.trim())) {
      return '租户编码需以小写字母开头，仅含小写字母、数字、下划线或中划线，长度 2~64';
    }
  }
  if (!form.tenantName.trim()) return '请填写租户名称';
  if (
    form.boundDomain.trim() &&
    !/^[a-zA-Z0-9][a-zA-Z0-9.-]{0,127}$/.test(form.boundDomain.trim())
  ) {
    return '绑定域名格式不正确';
  }
  if (form.maxUsers !== null && form.maxUsers !== undefined && form.maxUsers <= 0) {
    return '账号额度必须大于 0';
  }
  return '';
}

async function save() {
  const error = validateForm();
  if (error) {
    formError.value = error;
    return;
  }
  formError.value = '';
  saving.value = true;
  try {
    const payloadBase = {
      tenantName: form.tenantName.trim(),
      expireAt: toExpireAt(form.expireDate),
      maxUsers: form.maxUsers ?? undefined,
      contactPerson: form.contactPerson.trim(),
      contactPhone: form.contactPhone.trim(),
      boundDomain: form.boundDomain.trim(),
    };
    if (editingId.value) {
      await updateTenant({ id: editingId.value, ...payloadBase });
      toast('租户已更新', { type: 'success' });
    } else {
      await createTenant({
        tenantCode: form.tenantCode.trim(),
        tenantType: form.tenantType,
        isolationMode: 'ROW',
        ...payloadBase,
      });
      toast('租户已创建', { type: 'success' });
    }
    dialogOpen.value = false;
    await load();
  } catch (e) {
    formError.value = e instanceof Error ? e.message : '保存失败';
  } finally {
    saving.value = false;
  }
}

async function toggleStatus(row: Tenant) {
  try {
    await changeTenantStatus(row.id, row.status === 'ACTIVE' ? 'DISABLED' : 'ACTIVE');
    await load();
  } catch (e) {
    toast(e instanceof Error ? e.message : '状态更新失败', { type: 'error' });
  }
}

async function remove(row: Tenant) {
  if (!window.confirm(`确认删除租户「${row.tenantName}」？`)) return;
  try {
    await deleteTenant(row.id);
    toast('租户已删除', { type: 'success' });
    await load();
  } catch (e) {
    toast(e instanceof Error ? e.message : '删除失败', { type: 'error' });
  }
}

function openPackageConfig(row: Tenant) {
  packageTenant.value = row;
  packageDialogOpen.value = true;
}

async function onPackageSaved() {
  await load();
}

onMounted(() => {
  void load().catch(() => undefined);
});
</script>

<template>
  <div class="tenant-page">
    <LxPageHeader
      subtitle="维护共享库多租户身份、联系人、账号额度与产品包；产品包会自动同步租户权限池。"
      title="租户管理"
    >
      <template #actions>
        <LxButton
          v-perm="'system:package:list'"
          variant="secondary"
          @click="router.push('/system/package')"
          >产品包管理
        </LxButton>
        <LxButton
          v-if="canProvision"
          v-perm="'system:tenant:provision'"
          @click="provisionOpen = true"
        >
          开通租户
        </LxButton>
        <LxButton v-perm="'system:tenant:create'" variant="primary" @click="openCreate"
          >新建租户
        </LxButton>
      </template>
    </LxPageHeader>

    <LxFilterBar
      :loading="loading"
      @reset="
        keyword = '';
        status = '';
        applyFilters({});
      "
      @search="applyFilters({ keyword: keyword, status: status })"
    >
      <LxInput v-model="keyword" aria-label="租户关键字" placeholder="租户编码、名称或联系人" />
      <LxSelect
        v-model="status"
        :options="[
          { value: '', label: '全部' },
          { value: 'ACTIVE', label: '启用' },
          { value: 'DISABLED', label: '停用' },
        ]"
        label="租户状态"
      />
    </LxFilterBar>

    <div v-if="error" class="page-error" role="alert">
      <span>租户列表加载失败，请重试。</span>
      <LxButton size="sm" variant="secondary" @click="load">重新加载</LxButton>
    </div>

    <LxDataTable
      :columns="columns"
      :loading="loading"
      :row-key="(row: Tenant) => row.id"
      :rows="rows"
      density="compact"
      label="租户列表"
      @sort-change="changeSort"
    >
      <template #tenantName="{ row }">
        <div class="tenant-name-cell">
          <span class="type-tag">{{ row.tenantType === 'PLATFORM' ? '平台' : '企业' }}</span>
          <span>{{ row.tenantName }}</span>
        </div>
      </template>
      <template #quota="{ row }">
        <span :class="['metric-tag', { 'is-muted': row.maxUsers == null }]">
          {{ formatQuota(row.maxUsers) }}
        </span>
      </template>
      <template #expireAt="{ row }">
        <span :class="['metric-tag', { 'is-muted': !row.expireAt }]">
          {{ formatExpire(row.expireAt) }}
        </span>
      </template>
      <template #package="{ row }">
        <span v-if="row.packageName" class="package-tag">{{ row.packageName }}</span>
        <span v-else class="package-empty">未绑定</span>
      </template>
      <template #status="{ row }">
        <LxStatusTag :status="row.status" />
      </template>
      <template #actions="{ row }">
        <div class="table-actions">
          <LxButton v-perm="'system:tenant:update'" size="sm" variant="ghost" @click="openEdit(row)"
            >编辑
          </LxButton>
          <LxButton
            v-if="row.tenantType !== 'PLATFORM'"
            v-perm="'system:tenant:assign-package'"
            size="sm"
            variant="ghost"
            @click="openPackageConfig(row)"
            >产品包
          </LxButton>
          <LxButton
            v-perm="'system:tenant:update'"
            size="sm"
            variant="ghost"
            @click="toggleStatus(row)"
          >
            {{ row.status === 'ACTIVE' ? '停用' : '启用' }}
          </LxButton>
          <LxButton v-perm="'system:tenant:delete'" size="sm" variant="danger" @click="remove(row)"
            >删除
          </LxButton>
        </div>
      </template>
    </LxDataTable>
    <LxPagination v-model:page="pageNum" v-model:size="pageSize" :total="total" @change="load" />

    <LxDialog v-model:open="dialogOpen" :title="editingId ? '编辑租户' : '新建租户'" width="680px">
      <form class="form-grid" @submit.prevent="save">
        <div v-if="formError" class="form-error" role="alert">{{ formError }}</div>
        <label
          >租户编码
          <LxInput v-model="form.tenantCode" :disabled="!!editingId" />
        </label>
        <label
          >租户名称
          <LxInput v-model="form.tenantName" />
        </label>
        <label
          >租户类型
          <LxSelect
            v-model="form.tenantType"
            :disabled="!!editingId"
            :options="[
              { value: 'ENTERPRISE', label: '企业租户' },
              { value: 'PLATFORM', label: '平台租户' },
            ]"
            label="租户类型"
          />
        </label>
        <label
          >联系人
          <LxInput v-model="form.contactPerson" placeholder="请输入联系人" />
        </label>
        <label
          >联系电话
          <LxInput v-model="form.contactPhone" placeholder="请输入联系电话" />
        </label>
        <label
          >绑定域名
          <LxInput v-model="form.boundDomain" placeholder="如 app.example.com" />
        </label>
        <label
          >账号额度
          <LxInputNumber v-model="form.maxUsers" :min="1" placeholder="留空表示不限制" />
        </label>
        <label
          >过期时间
          <LxDatePicker v-model="form.expireDate" clearable placeholder="留空表示不限制" />
        </label>
        <label class="form-field--full">
          隔离模式
          <span class="isolation-readonly">共享库（ROW）</span>
        </label>
      </form>
      <template #footer>
        <LxButton variant="ghost" @click="dialogOpen = false">取消</LxButton>
        <LxButton :loading="saving" variant="primary" @click="save">保存</LxButton>
      </template>
    </LxDialog>

    <ProvisionTenantDialog
      v-if="provisionOpen"
      v-model:open="provisionOpen"
      @saved="onPackageSaved"
    />
    <TenantPackageDialog
      v-model:open="packageDialogOpen"
      :tenant="packageTenant"
      @saved="onPackageSaved"
    />
  </div>
</template>

<style lang="scss" scoped>
.tenant-page {
  display: grid;
  gap: var(--c-s4);
}

.tenant-name-cell {
  display: flex;
  align-items: center;
  gap: var(--c-s2);
  white-space: nowrap;
}

.type-tag,
.metric-tag,
.package-tag {
  display: inline-flex;
  height: 22px;
  padding: 0 7px;
  align-items: center;
  border-radius: 4px;
  background: var(--c-sunken);
  color: var(--c-ink-600);
  font-size: var(--c-text-sm);
}

.metric-tag.is-muted,
.package-empty {
  color: var(--c-ink-400);
}

.package-tag {
  background: var(--c-info-bg);
  color: var(--c-info-fg);
}

.table-actions {
  display: flex;
  gap: var(--c-s1);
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

.form-field--full,
.form-error {
  grid-column: 1 / -1;
}

.form-error {
  padding: var(--c-s2) var(--c-s3);
  border: 1px solid var(--c-danger-fg);
  border-radius: var(--c-r-sm);
  background: var(--c-danger-bg);
  color: var(--c-danger-fg);
  font-size: var(--c-text-sm);
}

.isolation-readonly {
  display: flex;
  height: var(--c-h-control);
  padding: 0 var(--c-s3);
  align-items: center;
  border: 1px solid var(--c-line);
  border-radius: var(--c-r-sm);
  background: var(--c-sunken);
  color: var(--c-ink-500);
}

@media (max-width: 767px) {
  .form-grid {
    grid-template-columns: minmax(0, 1fr);
  }
}
</style>
