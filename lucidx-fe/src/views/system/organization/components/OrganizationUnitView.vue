<script lang="ts" setup>
import { computed, onMounted, ref } from 'vue';
import {
  deleteDepartment,
  deleteOrganization,
  deletePost,
  getDepartmentTree,
  getOrganizationOptions,
  getOrganizationPage,
  getPostPage,
} from '@/api/organization';
import LxButton from '@/components/ui/LxButton.vue';
import LxDialog from '@/components/ui/LxDialog.vue';
import LxInput from '@/components/ui/LxInput.vue';
import LxSelect from '@/components/ui/LxSelect.vue';
import LxStatusTag from '@/components/ui/LxStatusTag.vue';
import { type LxColumn, LxDataTable } from '@/components/data';
import LxFilterBar from '@/components/data/LxFilterBar.vue';
import LxPagination from '@/components/data/LxPagination.vue';
import LxPageHeader from '@/components/patterns/LxPageHeader.vue';
import LxEmptyState from '@/components/patterns/LxEmptyState.vue';
import { useTable } from '@/composables/useTable';
import type { Department, Organization } from '@/types/organization';
import type { LxTableQuery } from '@/types/table';
import { type DirectoryKind, directoryLabels, type DirectoryRow } from '../organizationModel';
import { departmentIds, flattenDepartments } from '../organizationTree';
import OrganizationUnitForm from './OrganizationUnitForm.vue';

// 版式 2 / 动效 1 / 密度 7 / 材质 2 / 排版 2，沿用 Framed Sheet 与语义令牌。
const props = defineProps<{ kind: DirectoryKind }>();
const label = computed(() => directoryLabels[props.kind]);
const subtitle = computed(
  () =>
    ({
      organization: '维护当前租户内的组织与启停状态。',
      department: '选择组织后维护部门层级，支持展开、筛选和引用保护。',
      post: '维护组织岗位。岗位不自动授予角色权限。',
    })[props.kind],
);
const keyword = ref('');
const status = ref('');
const organizationId = ref('');
const organizations = ref<Organization[]>([]);
const optionError = ref('');
const tree = ref<Department[]>([]);
const expanded = ref(new Set<string>());
let expandedInitialized = false;
let treeRequest = 0;
const formOpen = ref(false);
const editing = ref<DirectoryRow>();
const deleting = ref<DirectoryRow>();
const deleteError = ref('');
const deleteSaving = ref(false);

async function fetchRows(query: LxTableQuery) {
  if (props.kind === 'organization') {
    const result = await getOrganizationPage(query);
    return {
      ...result,
      records: result.records.map((row) => ({
        ...row,
        code: row.organizationCode,
        name: row.organizationName,
      })),
    };
  }
  if (props.kind === 'post') {
    const result = await getPostPage(query);
    return {
      ...result,
      records: result.records.map((row) => ({ ...row, code: row.postCode, name: row.postName })),
    };
  }
  const id = String(query.filters.organizationId ?? organizationId.value);
  const current = ++treeRequest;
  let result: Department[] = [];
  try {
    result = id ? await getDepartmentTree(id) : [];
  } catch (cause) {
    if (current === treeRequest) tree.value = [];
    throw cause;
  }
  if (current === treeRequest) {
    tree.value = result;
    if (!expandedInitialized) {
      expanded.value = new Set(result.map((row) => row.id));
      expandedInitialized = true;
    }
  }
  return {
    records: [] as DirectoryRow[],
    total: departmentIds(result).length,
    pageNum: 1,
    pageSize: 10,
  };
}

const table = useTable<DirectoryRow>({ fetchData: fetchRows });
const displayRows = computed(() =>
  props.kind === 'department'
    ? flattenDepartments(
        tree.value,
        expanded.value,
        String(table.filters.value.keyword ?? ''),
        String(table.filters.value.status ?? ''),
      ).map((row) => ({
        ...row,
        code: row.departmentCode,
        name: row.departmentName,
        hasChildren: !!row.children.length,
      }))
    : table.rows.value,
);
const organizationOptions = computed(() => [
  { value: '', label: props.kind === 'department' ? '请选择组织' : '全部组织' },
  ...organizations.value.map((row) => ({
    value: row.id,
    label: `${row.organizationName}${row.status === 'ACTIVE' ? '' : '（停用）'}`,
  })),
]);
const selectedActive = computed(
  () => organizations.value.find((row) => row.id === organizationId.value)?.status === 'ACTIVE',
);
const columns = computed<LxColumn<DirectoryRow>[]>(() => [
  { id: 'name', header: `${label.value}名称`, key: 'name', width: 'wide', slot: 'name' },
  { id: 'code', header: '编码', key: 'code', width: 'medium', mono: true },
  ...(props.kind === 'organization'
    ? []
    : [
        {
          id: 'organization',
          header: '所属组织',
          width: 'long' as const,
          value: (row: DirectoryRow) =>
            organizations.value.find((value) => value.id === row.organizationId)
              ?.organizationName ?? '',
        },
      ]),
  { id: 'sort', header: '排序', key: 'sortNo', width: 'short' },
  { id: 'status', header: '状态', key: 'status', width: 'short', slot: 'status' },
  { id: 'actions', header: '操作', width: 'long', slot: 'actions' },
]);
const hasFilter = computed(() => !!table.filters.value.keyword || !!table.filters.value.status);

function refresh() {
  return table.load().catch(() => {
    table.rows.value = [];
    table.total.value = 0;
    return undefined;
  });
}

async function search() {
  await table
    .applyFilters({
      keyword: keyword.value,
      status: status.value,
      organizationId: organizationId.value,
    })
    .catch(() => {
      table.rows.value = [];
      table.total.value = 0;
    });
}

async function initialize() {
  optionError.value = '';
  try {
    if (props.kind !== 'organization') {
      organizations.value = await getOrganizationOptions(props.kind);
      if (props.kind === 'department' && !organizationId.value) {
        organizationId.value =
          organizations.value.find((row) => row.status === 'ACTIVE')?.id ??
          organizations.value[0]?.id ??
          '';
      }
    }
    await search();
  } catch (cause) {
    optionError.value = cause instanceof Error ? cause.message : '组织选项加载失败';
  }
}

function selectOrganization() {
  expandedInitialized = false;
  void search();
}

function toggle(id: string) {
  const next = new Set(expanded.value);
  if (next.has(id)) next.delete(id);
  else next.add(id);
  expanded.value = next;
}

function openCreate() {
  editing.value = undefined;
  formOpen.value = true;
}

function openEdit(row: DirectoryRow) {
  editing.value = row;
  formOpen.value = true;
}

function openDelete(row: DirectoryRow) {
  deleting.value = row;
  deleteError.value = '';
}

async function remove() {
  if (!deleting.value || deleteSaving.value) return;
  deleteSaving.value = true;
  deleteError.value = '';
  try {
    await { organization: deleteOrganization, department: deleteDepartment, post: deletePost }[
      props.kind
    ](deleting.value.id, deleting.value.revision);
    deleting.value = undefined;
    await refresh();
  } catch (cause) {
    deleteError.value = cause instanceof Error ? cause.message : '删除失败，请重试';
  } finally {
    deleteSaving.value = false;
  }
}

onMounted(initialize);
defineOptions({ name: 'OrganizationUnitView' });
</script>

<template>
  <div class="directory-page">
    <LxPageHeader :subtitle="subtitle" :title="`${label}管理`">
      <template #actions>
        <LxButton
          v-perm="`system:${kind}:create`"
          :disabled="kind === 'department' && !selectedActive"
          variant="primary"
          @click="openCreate"
          >新建{{ label }}
        </LxButton>
      </template>
    </LxPageHeader>
    <LxFilterBar
      :loading="table.loading.value"
      @reset="
        keyword = '';
        status = '';
        search();
      "
      @search="search"
    >
      <LxSelect
        v-if="kind !== 'organization'"
        v-model="organizationId"
        :options="organizationOptions"
        filterable
        label="筛选组织"
        @update:model-value="selectOrganization"
      />
      <LxInput
        v-model="keyword"
        :aria-label="`${label}关键字`"
        :placeholder="`${label}名称或编码`"
      />
      <LxSelect
        v-model="status"
        :label="`${label}状态`"
        :options="[
          { value: '', label: '全部状态' },
          { value: 'ACTIVE', label: '启用' },
          { value: 'DISABLED', label: '停用' },
        ]"
      />
    </LxFilterBar>
    <div v-if="optionError || table.error.value" class="directory-page__error" role="alert">
      <span>{{ optionError || `${label}加载失败，请重试` }}</span>
      <LxButton size="sm" @click="initialize">重新加载</LxButton>
    </div>
    <div v-if="kind === 'department' && organizationId" class="directory-page__tools">
      <LxButton size="sm" variant="secondary" @click="expanded = new Set(departmentIds(tree))"
        >展开全部
      </LxButton>
      <LxButton size="sm" variant="ghost" @click="expanded = new Set()">收起全部</LxButton>
      <span>共 {{ table.total.value }} 个部门</span>
    </div>
    <LxEmptyState
      v-if="kind === 'department' && !organizationId && !table.loading.value"
      description="请先在组织管理中建立组织，再维护部门结构。"
      title="暂无组织"
    />
    <LxDataTable
      v-else
      :columns="columns"
      :label="`${label}列表`"
      :loading="table.loading.value"
      :row-key="(row: DirectoryRow) => row.id"
      :rows="displayRows"
      density="compact"
      :filtered="hasFilter"
      :empty-text="hasFilter ? `没有匹配的${label}，请调整筛选条件` : `暂无${label}`"
    >
      <template #name="{ row }">
        <div
          :style="{ paddingInlineStart: `calc(${row.depth ?? 0} * var(--c-s4))` }"
          class="directory-page__name"
        >
          <button
            v-if="kind === 'department' && row.hasChildren"
            :aria-expanded="hasFilter || expanded.has(row.id)"
            :aria-label="`${expanded.has(row.id) ? '收起' : '展开'}${row.name}`"
            type="button"
            @click="toggle(row.id)"
          >
            {{ hasFilter || expanded.has(row.id) ? '▾' : '▸' }}
          </button>
          <span>{{ row.name }}</span>
        </div>
      </template>
      <template #status="{ row }">
        <LxStatusTag :status="row.status" />
      </template>
      <template #actions="{ row }">
        <div class="directory-page__actions">
          <LxButton
            v-perm="`system:${kind}:update`"
            size="sm"
            variant="ghost"
            @click="openEdit(row)"
            >编辑
          </LxButton>
          <LxButton
            v-perm="`system:${kind}:delete`"
            size="sm"
            variant="danger"
            @click="openDelete(row)"
            >删除
          </LxButton>
        </div>
      </template>
    </LxDataTable>
    <LxPagination
      v-if="kind !== 'department'"
      v-model:page="table.pageNum.value"
      v-model:size="table.pageSize.value"
      :total="table.total.value"
      @change="refresh"
    />
    <OrganizationUnitForm
      v-model:open="formOpen"
      :kind="kind"
      :organization-id="organizationId"
      :organizations="organizations"
      :row="editing"
      @saved="refresh"
    />
    <LxDialog
      :dismissible="!deleteSaving"
      :open="!!deleting"
      :title="`删除${label}`"
      @update:open="!$event && (deleting = undefined)"
    >
      <p>确认删除{{ label }}「{{ deleting?.name }}」？存在子节点或成员引用时不会删除。</p>
      <p v-if="deleteError" class="directory-page__error" role="alert">{{ deleteError }}</p>
      <template #footer>
        <LxButton :disabled="deleteSaving" variant="ghost" @click="deleting = undefined"
          >取消
        </LxButton>
        <LxButton :loading="deleteSaving" variant="danger" @click="remove">确认删除</LxButton>
      </template>
    </LxDialog>
  </div>
</template>

<style lang="scss" scoped>
.directory-page {
  display: grid;
  min-width: 0;
  gap: var(--c-s4);
}

.directory-page__error {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: var(--c-s3);
  padding: var(--c-s3);
  border-radius: var(--c-r-sm);
  background: var(--c-danger-bg);
  color: var(--c-danger-fg);
  overflow-wrap: anywhere;
}

.directory-page__tools,
.directory-page__actions,
.directory-page__name {
  display: flex;
  align-items: center;
  gap: var(--c-s2);
}

.directory-page__tools span {
  margin-left: auto;
  color: var(--c-ink-500);
  font-size: var(--c-text-sm);
}

.directory-page__name button {
  width: var(--c-h-control-sm);
  height: var(--c-h-control-sm);
  border: 0;
  border-radius: var(--c-r-sm);
  background: transparent;
  color: var(--c-ink-700);
  cursor: pointer;
}

.directory-page__name button:focus-visible {
  outline: 2px solid var(--c-brand-500);
}

@media (hover: hover) and (pointer: fine) {
  .directory-page__name button:hover {
    background: var(--c-hover);
  }
}

@supports (content-visibility: auto) {
  .directory-page :deep(tbody tr) {
    content-visibility: auto;
    contain-intrinsic-size: auto var(--c-h-row-compact);
  }
}
</style>
