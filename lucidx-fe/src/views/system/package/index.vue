<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue';
import { getPackagePage } from '@/api/package';
import { LxDataTable, type LxColumn } from '@/components/data';
import LxFilterBar from '@/components/data/LxFilterBar.vue';
import LxPagination from '@/components/data/LxPagination.vue';
import LxPageHeader from '@/components/patterns/LxPageHeader.vue';
import LxButton from '@/components/ui/LxButton.vue';
import LxInput from '@/components/ui/LxInput.vue';
import LxIcon from '@/components/ui/LxIcon.vue';
import LxSelect from '@/components/ui/LxSelect.vue';
import { toast } from '@/composables/useToast';
import { useTable } from '@/composables/useTable';
import { useAuthStore } from '@/stores/auth';
import type { ProductPackage } from '@/types/system';
import PackageFormDialog from './components/PackageFormDialog.vue';
import PackageSubscribersDialog from './components/PackageSubscribersDialog.vue';
import PackageDeleteDialog from './components/PackageDeleteDialog.vue';

defineOptions({ name: 'PackageView' });
const auth = useAuthStore();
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
} = useTable<ProductPackage>({ urlKey: 'package', fetchData: getPackagePage });
const table = ref<{ getScrollElement: () => HTMLElement | undefined }>();
const keyword = ref(String(filters.value.keyword ?? ''));
const binding = ref(String(filters.value.binding ?? ''));
const created = ref('');
const editor = ref<{ mode: 'view' | 'copy' | 'edit' | 'create'; target?: ProductPackage }>();
const removing = ref<ProductPackage>();
const subscribers = ref<ProductPackage>();
const platform = computed(() => auth.profile?.tenantCode === 'platform' && !auth.actingTenantCode);
const canReadMenu = computed(() => auth.hasPermission('system:menu:list'));
const canSeeSubscribers = computed(
  () => platform.value && auth.hasPermission('system:tenant:list'),
);
const canCreate = computed(() => platform.value && auth.hasPermission('system:package:create'));
const canEdit = computed(() => platform.value && auth.hasPermission('system:package:update'));
const pending = computed(
  () =>
    keyword.value.trim() !== (filters.value.keyword ?? '') ||
    binding.value !== (filters.value.binding ?? ''),
);
const hasFilters = computed(() =>
  Object.values(filters.value).some((value) => String(value ?? '').trim().length > 0),
);

watch(filters, (current) => {
  keyword.value = String(current.keyword ?? '');
  binding.value = String(current.binding ?? '');
});
const locked = computed(() => loading.value || !!error.value);
const columns: LxColumn<ProductPackage>[] = [
  {
    id: 'packageCode',
    header: '产品包名称 / 编码',
    slot: 'identity',
    width: 193,
    sortable: true,
    sortField: 'package_name',
  },
  { id: 'resourceStats', header: '资源统计', slot: 'stats', width: 197 },
  { id: 'tenantCount', header: '绑定租户', slot: 'subscribers', width: 100 },
  { id: 'remark', header: '备注', slot: 'remark', width: 199, sortable: true, sortField: 'remark' },
  { id: 'actions', header: '操作', slot: 'actions', width: 'auto' },
];
watch([pageNum, pageSize, filters], () => {
  const scroll = table.value?.getScrollElement();
  if (scroll) scroll.scrollTop = 0;
});

function unclassified(row: ProductPackage) {
  const known = Number(row.menuCount) + Number(row.buttonCount) + Number(row.apiCount);
  return Math.max(0, Number(row.totalResourceCount) - known);
}

async function reload() {
  if (loading.value) return;
  try {
    const page = await load();
    if (page && !page.records.length && pageNum.value > 1) {
      pageNum.value = Math.max(1, Math.ceil(Number(page.total) / pageSize.value));
      await load();
    }
  } catch {
    // 写操作已经完成时只重试列表，避免将刷新异常误报为保存失败。
  }
}
async function search(reset = false) {
  if (loading.value && !pending.value && !reset) return;
  if (reset) {
    keyword.value = '';
    binding.value = '';
  }
  created.value = '';
  try {
    await applyFilters({ keyword: keyword.value.trim(), binding: binding.value });
  } catch {
    // useTable 保留最近一次查询条件和错误，模板收起旧数据并提供重试。
  }
}
function showNew() {
  keyword.value = created.value;
  binding.value = '';
  void search();
}
function closeSubscribers(refreshList: boolean) {
  subscribers.value = undefined;
  if (refreshList) void reload();
}
async function saved(code?: string) {
  const copy = editor.value?.mode === 'copy';
  editor.value = undefined;
  toast(code ? (copy ? '已复制为新产品包' : '产品包已创建') : '产品包已保存', { type: 'success' });
  if (code) {
    created.value = code;
    pageNum.value = 1;
  }
  await reload();
  if (code && rows.value.some((item) => item.packageCode === code)) created.value = '';
}
async function deleted() {
  removing.value = undefined;
  toast('产品包已删除', { type: 'success' });
  await reload();
}
onMounted(reload);
</script>

<template>
  <div class="package-page">
    <LxPageHeader
      title="产品包管理"
      subtitle="配置企业可用的资源范围，核对绑定租户和权限变更影响。"
    >
      <template #actions>
        <LxButton
          icon-only
          title="刷新产品包列表"
          aria-label="刷新产品包列表"
          :disabled="loading"
          @click="reload"
          ><LxIcon name="refresh" :size="16"
        /></LxButton>
        <LxButton
          v-if="canCreate"
          variant="primary"
          :disabled="locked || !canReadMenu"
          @click="editor = { mode: 'create' }"
          >新建产品包</LxButton
        >
      </template>
    </LxPageHeader>
    <LxFilterBar :loading="loading && !pending" @search="search()" @reset="search(true)">
      <LxInput
        v-model="keyword"
        aria-label="产品包关键字"
        placeholder="产品包名称或编码"
        clearable
      />
      <LxSelect
        v-model="binding"
        label="绑定状态"
        :options="[
          { value: '', label: '全部绑定状态' },
          { value: 'BOUND', label: '已绑定' },
          { value: 'UNBOUND', label: '未绑定' },
        ]"
      />
    </LxFilterBar>
    <div v-if="error" class="notice failure" role="alert">
      产品包列表加载失败，请重试。<LxButton size="sm" @click="reload">重新加载</LxButton>
    </div>
    <template v-else>
      <div v-if="!canReadMenu && (canCreate || canEdit)" class="notice">
        配置产品包资源需要菜单目录查看权限。
      </div>
      <div
        v-if="created && !loading && !rows.some((item) => item.packageCode === created)"
        class="notice"
      >
        新产品包不在当前列表中。<LxButton size="sm" @click="showNew">查看新产品包</LxButton>
      </div>
      <LxDataTable
        ref="table"
        :columns="columns"
        :loading="loading"
        :row-key="(row: ProductPackage) => row.id"
        :rows="rows"
        density="compact"
        label="产品包列表"
        :filtered="hasFilters"
        :empty-text="hasFilters ? '没有匹配的产品包，请调整筛选条件' : '暂无产品包'"
        :sorts="sorts"
        scroll-memory-key="package"
        @sort-change="changeSort"
      >
        <template #identity="{ row }"
          ><div class="pair">
            <strong>{{ row.packageName }}</strong><code>{{ row.packageCode }}</code>
          </div></template
        >
        <template #stats="{ row }">
          <div class="pair stats" title="菜单数包含目录">
            <div class="total">
              <span>共 {{ row.totalResourceCount }} 项资源</span>
              <span v-if="unclassified(row)" class="unclassified"
                >{{ unclassified(row) }} 项待核对</span
              >
            </div>
            <span
              >{{ row.menuCount }} 菜单 · {{ row.buttonCount }} 按钮 · {{ row.apiCount }} 接口</span
            >
          </div>
        </template>
        <template #subscribers="{ row }">
          <LxButton
            v-if="canSeeSubscribers && Number(row.tenantCount) > 0"
            :disabled="locked"
            size="sm"
            variant="ghost"
            :aria-label="'查看 ' + row.packageName + ' 绑定的 ' + row.tenantCount + ' 家企业'"
            @click="subscribers = row"
          >
            {{ row.tenantCount }} 家
          </LxButton>
          <span v-else class="subscribers">{{
            Number(row.tenantCount) > 0 ? row.tenantCount + ' 家' : '未绑定'
          }}</span>
        </template>
        <template #remark="{ row }"
          ><span class="remark" :title="row.remark || ''">{{ row.remark || '—' }}</span></template
        >
        <template #actions="{ row }">
          <div class="table-actions">
            <LxButton
              size="sm"
              variant="ghost"
              :disabled="locked"
              @click="editor = { mode: 'view', target: row }"
              >详情</LxButton
            >
            <LxButton
              v-if="canEdit"
              size="sm"
              variant="ghost"
              :disabled="locked || !canReadMenu"
              @click="editor = { mode: 'edit', target: row }"
              >编辑</LxButton
            >
            <LxButton
              v-if="canCreate"
              size="sm"
              variant="ghost"
              :disabled="locked || !canReadMenu"
              @click="editor = { mode: 'copy', target: row }"
              >复制</LxButton
            >
            <LxButton
              v-if="platform"
              v-perm="'system:package:delete'"
              size="sm"
              variant="danger"
              :disabled="locked || Number(row.tenantCount) !== 0"
              :aria-label="
                Number(row.tenantCount) > 0
                  ? '删除 ' + row.packageName + '（已绑定 ' + row.tenantCount + ' 个租户）'
                  : undefined
              "
              :title="Number(row.tenantCount) > 0 ? '请先在租户管理中解除绑定' : undefined"
              @click="removing = row"
              >删除</LxButton
            >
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
    <PackageFormDialog
      v-if="editor"
      :mode="editor.mode"
      :target="editor.target"
      :can-read-menu="canReadMenu"
      @close="editor = undefined"
      @saved="saved"
    />
    <PackageSubscribersDialog
      v-if="subscribers && canSeeSubscribers"
      :target="subscribers"
      @close="closeSubscribers"
    />
    <PackageDeleteDialog
      v-if="removing"
      :target="removing"
      @close="removing = undefined"
      @deleted="deleted"
    />
  </div>
</template>
<style scoped lang="scss">
.package-page {
  display: grid;
  min-width: 0;
  grid-template-columns: minmax(0, 1fr);
  gap: var(--c-s4);
  container-type: inline-size;
  :deep(.lx-data-table__table) {
    table-layout: fixed;
    min-width: 0 !important;
  }
  :deep(th),
  :deep(td) {
    padding: var(--c-s2);
    white-space: normal;
    overflow-wrap: anywhere;
  }
  :deep(.lx-pagination__jump .lx-input) {
    width: 88px;
  }
}
.pair {
  display: grid;
  grid-template-columns: minmax(0, 1fr);
  min-width: 0;
  gap: var(--c-s1);
  font-variant-numeric: tabular-nums;
  > :last-child {
    color: var(--c-ink-500);
    font-size: var(--c-text-sm);
  }
}
.total {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: var(--c-s1);
}
.unclassified {
  padding: 2px var(--c-s1);
  border-radius: var(--c-r-sm);
  color: var(--c-warning-fg);
  background: var(--c-warning-bg);
  font-size: var(--c-text-sm);
}
code {
  font-family: var(--c-font-mono);
}
strong {
  font-weight: 600;
}
.remark {
  display: -webkit-box;
  overflow: hidden;
  -webkit-box-orient: vertical;
  -webkit-line-clamp: 2;
  color: var(--c-ink-600);
  font-size: var(--c-text-md);
}
.subscribers {
  color: var(--c-ink-500);
  font-size: var(--c-text-md);
}
.table-actions {
  display: flex;
  align-items: center;
  gap: var(--c-s1);
  flex-wrap: wrap;
}
.notice {
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: var(--c-s2);
  font-size: var(--c-text-md);
  border-radius: var(--c-r-md);
  padding: var(--c-s3);
  color: var(--c-ink-600);
  background: var(--c-sunken);
}
.notice.failure {
  color: var(--c-danger-fg);
  background: var(--c-danger-bg);
}
@container (max-width:930px) {
  .package-page :deep(.lx-data-table__table),
  .package-page :deep(tbody) {
    display: block;
  }
  .package-page :deep(thead) {
    position: absolute;
    width: 1px;
    height: 1px;
    overflow: hidden;
    clip-path: inset(50%);
  }
  .package-page :deep(tbody tr) {
    display: grid;
    grid-template-columns: minmax(0, 1fr) minmax(0, 1fr) auto;
    gap: var(--c-s3);
    grid-template-areas: 'name stats bound' 'remark actions actions';
    align-items: center;
    border-bottom: 1px solid var(--c-line);
    padding: var(--c-s3);
  }
  .package-page :deep(td) {
    height: auto;
    min-width: 0;
    padding: 0;
    border: 0;
  }
  .package-page :deep([data-column='packageCode']) {
    grid-area: name;
  }
  .package-page :deep([data-column='resourceStats']) {
    grid-area: stats;
  }
  .package-page :deep([data-column='tenantCount']) {
    grid-area: bound;
    justify-self: end;
  }
  .package-page :deep([data-column='remark']) {
    grid-area: remark;
  }
  .package-page :deep([data-column='actions']) {
    grid-area: actions;
  }
  .package-page :deep(.lx-data-table__state) {
    grid-column: 1/-1;
  }
  .table-actions {
    justify-content: flex-end;
  }
}
@container (max-width:530px) {
  .package-page :deep(tbody tr) {
    grid-template-columns: minmax(0, 1fr) auto;
    grid-template-areas: 'name bound' 'stats stats' 'remark remark' 'actions actions';
    gap: var(--c-s2);
  }
  .stats {
    font-size: var(--c-text-md);
  }
  .table-actions {
    display: grid;
    grid-template-columns: repeat(auto-fit, minmax(54px, 1fr));
    border-top: 1px solid var(--c-line);
    padding-top: var(--c-s2);
    :deep(button) {
      min-height: 36px;
    }
  }
}
</style>
