<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue';
import { useRouter } from 'vue-router';
import { getTenantPage } from '@/api/tenant';
import { LxDataTable, type LxColumn } from '@/components/data';
import LxFilterBar from '@/components/data/LxFilterBar.vue';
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
import type { Tenant } from '@/types/system';
import ProvisionTenantDialog from './components/ProvisionTenantDialog.vue';
import TenantActionDialog from './components/TenantActionDialog.vue';
import TenantFormDialog from './components/TenantFormDialog.vue';
import TenantPackageDialog from './components/TenantPackageDialog.vue';
import { expiryDate, expired, tenantKind } from './tenantForm';

defineOptions({ name: 'TenantView' });
const router = useRouter();
const auth = useAuthStore();
const table = ref<{ getScrollElement: () => HTMLElement | undefined }>();
const created = ref('');
const provisionOpen = ref(false);
const packageDialogOpen = ref(false);
const packageTenant = ref<Tenant | null>(null);
const edit = ref<{ tenant?: Tenant }>();
const action = ref<{ tenant: Tenant; mode: 'status' | 'delete' | 'detail' }>();
const provisioningEnabled = ref(false);
let request = 0;
const {
  rows,
  total,
  loading,
  error,
  pageNum,
  pageSize,
  filters,
  sorts,
  load,
  applyFilters,
  changeSort,
} = useTable<Tenant>({
  urlKey: 'tenant',
  fetchData: async (query) => {
    const seq = ++request;
    const data = await getTenantPage(query);
    if (seq === request) provisioningEnabled.value = data.provisioningEnabled === true;
    return data;
  },
});
const keyword = ref(String(filters.value.keyword ?? ''));
const status = ref(String(filters.value.status ?? ''));
const validity = ref(String(filters.value.validity ?? ''));
const locked = computed(() => loading.value || !!error.value);
const pending = computed(
  () =>
    keyword.value.trim() !== (filters.value.keyword ?? '') ||
    status.value !== (filters.value.status ?? '') ||
    validity.value !== (filters.value.validity ?? ''),
);
const hasFilters = computed(() =>
  Object.values(filters.value).some((value) => String(value ?? '').trim().length > 0),
);

watch(filters, (current) => {
  keyword.value = String(current.keyword ?? '');
  status.value = String(current.status ?? '');
  validity.value = String(current.validity ?? '');
});
const platform = computed(() => auth.profile?.tenantCode === 'platform' && !auth.actingTenantCode);
const provisionOperator = computed(
  () =>
    platform.value &&
    !auth.roles.some((role) => /^(?:ROLE_)?ADMIN$/i.test(role)) &&
    ['system:tenant:provision', 'system:tenant:create', 'system:tenant:assign-package'].every(
      (access) => auth.hasPermission(access),
    ),
);
const canProvision = computed(() => provisionOperator.value && provisioningEnabled.value);
const columns: LxColumn<Tenant>[] = [
  {
    id: 'tenantCode',
    header: '租户名称 / 编码',
    slot: 'tenant',
    width: 174,
    sortable: true,
    sortField: 'tenant_name',
  },
  { id: 'contact', header: '联系人 / 电话', slot: 'contact', width: 134 },
  { id: 'package', header: '产品包 / 绑定域名', slot: 'package', width: 163 },
  { id: 'limits', header: '账号用量 / 到期日', slot: 'limits', width: 134 },
  { id: 'status', header: '状态', slot: 'status', width: 71, sortable: true, sortField: 'status' },
  { id: 'actions', header: '操作', slot: 'actions', width: 'auto' },
];

watch([pageNum, pageSize, filters], () => {
  const el = table.value?.getScrollElement();
  if (el) el.scrollTop = 0;
});
async function reload() {
  if (loading.value) return;
  try {
    const result = await load();
    if (result && !result.records.length && pageNum.value > 1) {
      pageNum.value = Math.max(1, Math.ceil(Number(result.total) / pageSize.value));
      await load();
    }
  } catch {
    // useTable 保存最新请求错误。刷新失败时保留原筛选，重试只重新读取列表。
  }
}
async function search(reset = false) {
  if (loading.value && !pending.value && !reset) return;
  if (reset) {
    keyword.value = '';
    status.value = '';
    validity.value = '';
  }
  created.value = '';
  try {
    await applyFilters({
      keyword: keyword.value.trim(),
      status: status.value,
      validity: validity.value,
    });
  } catch {
    // 读取失败后收起旧数据，页面提供重试。
  }
}
async function findCreated() {
  keyword.value = created.value;
  status.value = '';
  validity.value = '';
  await search();
}
function openPackage(tenant: Tenant) {
  if (locked.value || tenantKind(tenant) === 'PLATFORM') return;
  packageTenant.value = tenant;
  packageDialogOpen.value = true;
}
async function saved(code?: string, provisioned = false) {
  edit.value = undefined;
  if (!provisioned) toast(code ? '企业档案已创建' : '租户资料已更新', { type: 'success' });
  created.value = code ?? '';
  if (code) pageNum.value = 1;
  await reload();
  if (code && rows.value.some((item) => item.tenantCode === code)) created.value = '';
}
async function changed(message: string) {
  action.value = undefined;
  toast(message, { type: 'success' });
  await reload();
}
function quotaLabel(row: Tenant) {
  if (row.maxUsers == null || row.usedAccounts == null) return '';
  if (Number(row.usedAccounts) > row.maxUsers) return '超额';
  if (Number(row.usedAccounts) === row.maxUsers) return '已满';
  return '';
}
onMounted(reload);
</script>

<template>
  <div class="tenant-page">
    <LxPageHeader
      title="租户管理"
      :subtitle="
        canProvision
          ? '开通租户会初始化组织和首位管理员。新建租户只创建企业档案。'
          : '维护企业档案、账号额度、有效期和产品包，查看租户实际用量。'
      "
    >
      <template #actions>
        <LxButton
          icon-only
          aria-label="刷新租户列表"
          :disabled="loading"
          title="刷新租户列表"
          @click="reload"
          ><LxIcon name="refresh" :size="16"
        /></LxButton>
        <template v-if="platform">
          <LxButton
            v-perm="'system:package:list'"
            variant="secondary"
            @click="router.push('/system/package')"
            >产品包管理</LxButton
          >
          <LxButton
            v-if="canProvision"
            :disabled="locked"
            variant="primary"
            @click="provisionOpen = true"
            >开通租户</LxButton
          >
          <LxButton
            v-perm="'system:tenant:create'"
            :disabled="locked"
            :variant="canProvision ? 'secondary' : 'primary'"
            @click="edit = {}"
            >新建租户</LxButton
          >
        </template>
      </template>
    </LxPageHeader>
    <LxFilterBar :loading="loading && !pending" @reset="search(true)" @search="search()">
      <LxInput
        v-model="keyword"
        aria-label="租户关键字"
        clearable
        placeholder="租户编码、名称或联系人"
      />
      <LxSelect
        v-model="status"
        label="租户状态"
        :options="[
          { value: '', label: '全部状态' },
          { value: 'ACTIVE', label: '启用' },
          { value: 'DISABLED', label: '停用' },
        ]"
      />
      <LxSelect
        v-model="validity"
        label="租户有效期"
        :options="[
          { value: '', label: '全部有效期' },
          { value: 'EXPIRING', label: '30 天内到期' },
          { value: 'EXPIRED', label: '已过期' },
          { value: 'UNLIMITED', label: '长期有效' },
        ]"
      />
    </LxFilterBar>
    <div v-if="error" class="notice failure" role="alert">
      租户列表加载失败，请重试。<LxButton size="sm" @click="reload">重新加载</LxButton>
    </div>
    <template v-else>
      <div v-if="provisionOperator && !loading && !provisioningEnabled" class="notice">
        当前服务未启用自动开通。新建租户仅创建企业档案。
      </div>
      <div
        v-if="created && !loading && !rows.some((item) => item.tenantCode === created)"
        class="notice"
      >
        新租户不在当前列表中。<LxButton size="sm" @click="findCreated">查看新租户</LxButton>
      </div>
      <LxDataTable
        ref="table"
        :columns="columns"
        :loading="loading"
        :row-key="(row: Tenant) => row.id"
        :rows="rows"
        density="compact"
        label="租户列表"
        :filtered="hasFilters"
        :empty-text="hasFilters ? '没有匹配的租户，请调整查询条件' : '暂无租户'"
        :sorts="sorts"
        scroll-memory-key="tenant"
        @sort-change="changeSort"
      >
        <template #tenant="{ row }">
          <div class="pair tenant-name">
            <strong>{{ row.tenantName }}</strong>
            <div>
              <span class="type" :class="{ primary: tenantKind(row) === 'PLATFORM' }">{{
                tenantKind(row) === 'PLATFORM' ? '平台' : '企业'
              }}</span><code>{{ row.tenantCode }}</code>
            </div>
          </div>
        </template>
        <template #contact="{ row }">
          <div class="pair labelled">
            <span class="caption">联系人</span><span>{{ row.contactPerson || '未填写' }}</span>
            <span class="caption">电话</span><span>{{ row.contactPhone || '未填写' }}</span>
          </div>
        </template>
        <template #package="{ row }">
          <div class="pair labelled">
            <span class="caption">产品包</span>
            <span>{{
              tenantKind(row) === 'PLATFORM'
                ? '不适用'
                : row.packageName || (row.packageId ? '产品包信息异常' : '未绑定')
            }}</span>
            <span class="caption">域名</span><span>{{ row.boundDomain || '未绑定' }}</span>
          </div>
        </template>
        <template #limits="{ row }">
          <div class="pair labelled">
            <span class="caption">已用 / 额度</span>
            <span
              class="quota"
              :class="{ 'is-full': quotaLabel(row) }"
              title="账号用量 / 额度，含停用账号"
              >{{ row.usedAccounts ?? '—' }} / {{ row.maxUsers ?? '不限' }}
              {{ quotaLabel(row) }}</span
            >
            <span class="caption">到期日</span
            ><span :class="{ 'is-expired': expired(row.expireAt) }">{{
              row.expireAt ? expiryDate(row.expireAt) : '长期有效'
            }}</span>
          </div>
        </template>
        <template #status="{ row }">
          <div class="badges">
            <LxStatusTag :status="row.status" /><LxStatusTag
              v-if="expired(row.expireAt)"
              status="EXPIRED"
              label="已过期"
            />
          </div>
        </template>
        <template #actions="{ row }">
          <div class="table-actions">
            <LxButton
              size="sm"
              variant="ghost"
              :disabled="locked"
              @click="action = { tenant: row, mode: 'detail' }"
              >查看详情</LxButton
            >
            <template v-if="platform">
              <LxButton
                v-perm="'system:tenant:update'"
                size="sm"
                variant="ghost"
                :disabled="locked"
                @click="edit = { tenant: row }"
                >编辑</LxButton
              >
              <template v-if="tenantKind(row) === 'ENTERPRISE'">
                <LxButton
                  v-perm="'system:tenant:assign-package'"
                  size="sm"
                  variant="ghost"
                  :disabled="locked"
                  @click="openPackage(row)"
                  >产品包</LxButton
                >
                <LxButton
                  v-perm="'system:tenant:update'"
                  size="sm"
                  variant="ghost"
                  :disabled="locked"
                  @click="action = { tenant: row, mode: 'status' }"
                  >{{ row.status === 'ACTIVE' ? '停用' : '启用' }}</LxButton
                >
                <LxButton
                  v-perm="'system:tenant:delete'"
                  size="sm"
                  variant="danger"
                  :disabled="locked"
                  @click="action = { tenant: row, mode: 'delete' }"
                  >删除</LxButton
                >
              </template>
            </template>
          </div>
        </template>
      </LxDataTable>
      <LxPagination
        v-model:page="pageNum"
        v-model:size="pageSize"
        :disabled="loading"
        :total="total"
        @change="reload"
      />
    </template>
    <TenantFormDialog v-if="edit" :tenant="edit.tenant" @close="edit = undefined" @saved="saved" />
    <TenantActionDialog
      v-if="action"
      :tenant="action.tenant"
      :action="action.mode"
      @close="action = undefined"
      @saved="changed"
    />
    <ProvisionTenantDialog
      v-if="provisionOpen && canProvision"
      v-model:open="provisionOpen"
      @saved="(code) => saved(code, true)"
    />
    <TenantPackageDialog
      v-model:open="packageDialogOpen"
      :tenant="packageTenant"
      :can-read-menu="auth.hasPermission('system:menu:list')"
      @saved="reload"
    />
  </div>
</template>
<style lang="scss" scoped>
.tenant-page {
  display: grid;
  grid-template-columns: minmax(0, 1fr);
  min-width: 0;
  gap: var(--c-s4);
  container-type: inline-size;
  :deep(.lx-data-table__table) {
    table-layout: fixed;
    min-width: 0 !important;
  }
  :deep(.lx-filter-bar__fields) {
    grid-template-columns: minmax(0, 1.7fr) minmax(0, 1fr) minmax(0, 1fr);
  }
  :deep(th),
  :deep(td) {
    padding: var(--c-s2);
    white-space: normal;
    overflow-wrap: anywhere;
  }
  :deep(.lx-page-header__actions) {
    flex-wrap: wrap;
  }
  :deep(.lx-pagination__jump .lx-input) {
    width: 88px;
  }
}
.pair {
  display: grid;
  grid-template-columns: minmax(0, 1fr);
  align-items: baseline;
  gap: var(--c-s1);
  min-width: 0;
}
.pair > :last-child,
.caption {
  font-size: var(--c-text-sm);
  color: var(--c-ink-500);
}
.tenant-name strong {
  font-weight: 600;
}
.tenant-name > div {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: var(--c-s2);
}
.tenant-name code {
  font-family: var(--c-font-mono);
  overflow-wrap: anywhere;
}
.type {
  display: inline-flex;
  align-items: center;
  padding: 2px 6px;
  line-height: var(--c-lh-snug);
  background: var(--c-sunken);
  color: var(--c-ink-600);
  border-radius: var(--c-r-sm);
  &.primary {
    color: var(--c-info-fg);
    background: var(--c-info-bg);
  }
}
.caption {
  display: none;
}
.badges,
.table-actions {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: var(--c-s1);
}
.notice {
  display: flex;
  flex-wrap: wrap;
  gap: var(--c-s2);
  align-items: center;
  justify-content: space-between;
  padding: var(--c-s3);
  border-radius: var(--c-r-md);
  font-size: var(--c-text-md);
  background: var(--c-sunken);
  color: var(--c-ink-700);
}
.notice.failure {
  color: var(--c-danger-fg);
  background: var(--c-danger-bg);
}
.pair .is-expired,
.pair .is-full {
  color: var(--c-danger-fg);
}
@container (max-width: 980px) {
  .tenant-page :deep(.lx-data-table__table) {
    display: block;
  }
  .tenant-page :deep(thead) {
    position: absolute;
    width: 1px;
    height: 1px;
    overflow: hidden;
    clip-path: inset(50%);
  }
  .tenant-page :deep(tbody) {
    display: block;
  }
  .tenant-page :deep(tbody tr) {
    display: grid;
    grid-template-columns: repeat(3, minmax(0, 1fr));
    gap: var(--c-s3);
    grid-template-areas: 'identity identity status' 'contact package limits' 'actions actions actions';
    align-items: center;
    padding: var(--c-s3);
    border-bottom: 1px solid var(--c-line);
  }
  .tenant-page :deep(td) {
    padding: 0;
    min-width: 0;
    height: auto;
    border: 0;
  }
  .tenant-page :deep([data-column='tenantCode']) {
    grid-area: identity;
  }
  .tenant-page :deep([data-column='status']) {
    grid-area: status;
    justify-self: end;
  }
  .tenant-page :deep([data-column='contact']) {
    grid-area: contact;
  }
  .tenant-page :deep([data-column='package']) {
    grid-area: package;
  }
  .tenant-page :deep([data-column='limits']) {
    grid-area: limits;
  }
  .tenant-page :deep([data-column='actions']) {
    grid-area: actions;
  }
  .tenant-page :deep(.lx-data-table__state) {
    grid-column: 1/-1;
  }
  .labelled {
    grid-template-columns: 4.8em minmax(0, 1fr);
    font-size: var(--c-text-md);
    column-gap: var(--c-s2);
  }
  .caption {
    display: block;
  }
  .table-actions {
    justify-content: flex-end;
  }
}
@container (max-width: 665px) {
  .tenant-page :deep(.lx-filter-bar__fields) {
    grid-template-columns: repeat(2, minmax(0, 1fr));
    > :first-child {
      grid-column: 1/-1;
    }
  }
  .tenant-page :deep(tbody tr) {
    grid-template-columns: minmax(0, 1fr) auto;
    grid-template-areas: 'identity status' 'contact contact' 'package package' 'limits limits' 'actions actions';
    gap: var(--c-s2);
  }
  .tenant-page :deep(.lx-page-header__actions) {
    margin-left: 0;
  }
  .table-actions {
    display: grid;
    grid-template-columns: repeat(2, minmax(0, 1fr));
    border-top: 1px solid var(--c-line);
    padding-top: var(--c-s2);
    &:has(> :nth-child(5)),
    &:has(> :nth-child(3):last-child) {
      grid-template-columns: repeat(3, minmax(0, 1fr));
    }
    :deep(button) {
      min-height: 36px;
    }
  }
  .badges {
    flex-direction: column;
  }
}
</style>
