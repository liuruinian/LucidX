<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue';
import { getResourceTree } from '@/api/resource';
import {
  assignRoleResources,
  createRole,
  deleteRole,
  getRole,
  getRolePage,
  previewRoleResources,
  updateRole,
} from '@/api/role';
import LxButton from '@/components/ui/LxButton.vue';
import LxDialog from '@/components/ui/LxDialog.vue';
import LxInput from '@/components/ui/LxInput.vue';
import LxSelect from '@/components/ui/LxSelect.vue';
import LxStatusTag from '@/components/ui/LxStatusTag.vue';
import { LxDataTable, type LxColumn } from '@/components/data';
import LxFilterBar from '@/components/data/LxFilterBar.vue';
import LxPagination from '@/components/data/LxPagination.vue';
import LxTreeSelect, { type LxTreeNode } from '@/components/data/LxTreeSelect.vue';
import LxPageHeader from '@/components/patterns/LxPageHeader.vue';
import { useTable } from '@/composables/useTable';
import type { Resource, Role, RoleDiff } from '@/types/system';

defineOptions({ name: 'RoleView' });

const { rows, total, loading, pageNum, pageSize, load, applyFilters, changeSort } = useTable<Role>({
  fetchData: getRolePage,
});
const keyword = ref('');
const status = ref('');
const dialogOpen = ref(false);
const saving = ref(false);
const editingId = ref<string | null>(null);
const assignOpen = ref(false);
const assigning = ref(false);
const assigningRoleId = ref<string | null>(null);
const resourceTree = ref<Resource[]>([]);
const selectedResourceIds = ref<string[]>([]);
const diff = ref<RoleDiff | null>(null);

function emptyForm() {
  return {
    roleCode: '',
    roleName: '',
    dataScope: 'SELF',
    status: 'ACTIVE',
  };
}

const form = reactive(emptyForm());

const columns: LxColumn<Role>[] = [
  { id: 'roleCode', header: '角色编码', key: 'roleCode', width: 'medium' },
  { id: 'roleName', header: '角色名称', key: 'roleName', width: 'medium' },
  { id: 'dataScope', header: '数据范围', key: 'dataScope', width: 'short', slot: 'dataScope' },
  {
    id: 'protectedRole',
    header: '受保护',
    key: 'protectedRole',
    width: 'short',
    value: (row) => (row.protectedRole ? '是' : '否'),
  },
  { id: 'status', header: '状态', key: 'status', width: 'short', slot: 'status' },
  { id: 'actions', header: '操作', width: 'wide', slot: 'actions' },
];

function toTreeNodes(resources: Resource[]): LxTreeNode[] {
  return resources.map((resource) => ({
    id: resource.id,
    label: `${resource.resourceName}（${resource.resourceCode}）`,
    children: resource.children ? toTreeNodes(resource.children) : undefined,
  }));
}

const treeNodes = computed<LxTreeNode[]>(() => toTreeNodes(resourceTree.value));

function openCreate() {
  editingId.value = null;
  Object.assign(form, emptyForm());
  dialogOpen.value = true;
}

function openEdit(row: Role) {
  editingId.value = row.id;
  Object.assign(form, {
    roleCode: row.roleCode,
    roleName: row.roleName,
    dataScope: row.dataScope,
    status: row.status,
  });
  dialogOpen.value = true;
}

async function save() {
  saving.value = true;
  try {
    if (editingId.value) {
      await updateRole({
        id: editingId.value,
        roleName: form.roleName,
        dataScope: form.dataScope,
        status: form.status,
      });
    } else {
      await createRole({
        roleCode: form.roleCode,
        roleName: form.roleName,
        dataScope: form.dataScope,
      });
    }
    dialogOpen.value = false;
    await load();
  } finally {
    saving.value = false;
  }
}

async function openAssign(row: Role) {
  assigningRoleId.value = row.id;
  diff.value = null;
  const [detail, tree] = await Promise.all([getRole(row.id), getResourceTree()]);
  resourceTree.value = tree;
  selectedResourceIds.value = detail.resourceIds ?? [];
  assignOpen.value = true;
}

async function preview() {
  if (!assigningRoleId.value) return;
  diff.value = await previewRoleResources(assigningRoleId.value, selectedResourceIds.value);
}

async function saveAssign() {
  if (!assigningRoleId.value) return;
  assigning.value = true;
  try {
    await assignRoleResources(assigningRoleId.value, selectedResourceIds.value);
    assignOpen.value = false;
    await load();
  } finally {
    assigning.value = false;
  }
}

async function remove(row: Role) {
  if (row.protectedRole) return;
  if (!window.confirm(`确认删除角色「${row.roleName}」？`)) return;
  await deleteRole(row.id);
  await load();
}

onMounted(load);
</script>

<template>
  <div class="role-page">
    <LxPageHeader title="角色管理" subtitle="维护角色、数据范围与资源授权。">
      <template #actions>
        <LxButton v-perm="'system:role:create'" variant="primary" @click="openCreate"
          >新建角色</LxButton
        >
      </template>
    </LxPageHeader>

    <LxFilterBar
      @search="applyFilters({ keyword, status })"
      @reset="
        keyword = '';
        status = '';
        applyFilters({});
      "
    >
      <LxInput v-model="keyword" placeholder="角色编码或名称" aria-label="角色关键字" />
      <LxSelect
        v-model="status"
        label="角色状态"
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
      :row-key="(row: Role) => row.id"
      :loading="loading"
      label="角色列表"
      @sort-change="changeSort"
    >
      <template #dataScope="{ row }">
        <span class="scope-tag">
          {{ row.dataScope === 'SELF' ? '本人' : row.dataScope === 'TENANT' ? '本租户' : '全部' }}
        </span>
      </template>
      <template #status="{ row }">
        <LxStatusTag :status="row.status" />
      </template>
      <template #actions="{ row }">
        <div class="table-actions">
          <LxButton v-perm="'system:role:update'" size="sm" variant="ghost" @click="openEdit(row)"
            >编辑</LxButton
          >
          <LxButton v-perm="'system:role:assign'" size="sm" variant="ghost" @click="openAssign(row)"
            >资源授权</LxButton
          >
          <LxButton
            v-perm="'system:role:delete'"
            size="sm"
            variant="danger"
            :disabled="row.protectedRole"
            @click="remove(row)"
            >删除</LxButton
          >
        </div>
      </template>
    </LxDataTable>
    <LxPagination v-model:page="pageNum" v-model:size="pageSize" :total="total" @change="load" />

    <LxDialog v-model:open="dialogOpen" :title="editingId ? '编辑角色' : '新建角色'" width="560px">
      <form class="form-grid" @submit.prevent="save">
        <label>角色编码<LxInput v-model="form.roleCode" :disabled="!!editingId" /></label>
        <label>角色名称<LxInput v-model="form.roleName" /></label>
        <label
          >数据范围<LxSelect
            v-model="form.dataScope"
            label="数据范围"
            :options="[
              { value: 'SELF', label: 'SELF' },
              { value: 'DEPT', label: 'DEPT' },
              { value: 'ALL', label: 'ALL' },
              { value: 'CUSTOM', label: 'CUSTOM' },
            ]"
        /></label>
        <label v-if="editingId"
          >状态<LxSelect
            v-model="form.status"
            label="角色状态"
            :options="[
              { value: 'ACTIVE', label: '启用' },
              { value: 'DISABLED', label: '停用' },
            ]"
        /></label>
      </form>
      <template #footer>
        <LxButton variant="ghost" @click="dialogOpen = false">取消</LxButton>
        <LxButton variant="primary" :loading="saving" @click="save">保存</LxButton>
      </template>
    </LxDialog>

    <LxDialog v-model:open="assignOpen" title="资源授权" width="720px">
      <div class="assign-toolbar">
        <span>勾选节点后由服务端写时展开。</span>
        <LxButton size="sm" variant="ghost" @click="preview">预览差集</LxButton>
      </div>
      <p v-if="diff" class="diff">
        新增 {{ diff.added.length }}，移除 {{ diff.removed.length }}，展开后 {{ diff.total }} 条。
      </p>
      <div class="resource-tree">
        <LxTreeSelect v-model="selectedResourceIds" :items="treeNodes" />
      </div>
      <template #footer>
        <LxButton variant="ghost" @click="assignOpen = false">取消</LxButton>
        <LxButton variant="primary" :loading="assigning" @click="saveAssign">保存授权</LxButton>
      </template>
    </LxDialog>
  </div>
</template>

<style scoped lang="scss">
.role-page {
  display: grid;
  gap: var(--c-s4);
}

.scope-tag {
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

.assign-toolbar {
  display: flex;
  margin-bottom: var(--c-s3);
  align-items: center;
  justify-content: space-between;
  gap: var(--c-s3);
  color: var(--c-ink-600);
  font-size: var(--c-text-sm);
}

.diff {
  margin: 0 0 var(--c-s3);
  padding: var(--c-s2) var(--c-s3);
  border-radius: var(--c-r-sm);
  background: var(--c-info-bg);
  color: var(--c-info-fg);
}

.resource-tree {
  max-height: 420px;
  overflow-y: auto;
}

@media (max-width: 767px) {
  .form-grid {
    grid-template-columns: minmax(0, 1fr);
  }
}
</style>
