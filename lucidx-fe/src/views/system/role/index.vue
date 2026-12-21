<script lang="ts" setup>
import { computed, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue';
import { getMenuTree } from '@/api/menu';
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
import LxSwitch from '@/components/ui/LxSwitch.vue';
import { LxDataTable, type LxColumn } from '@/components/data';
import LxFilterBar from '@/components/data/LxFilterBar.vue';
import LxPagination from '@/components/data/LxPagination.vue';
import LxPageHeader from '@/components/patterns/LxPageHeader.vue';
import { toast } from '@/composables/useToast';
import { useTable } from '@/composables/useTable';
import type { Resource, Role, RoleDiff } from '@/types/system';
import RoleResourceTree from './components/RoleResourceTree.vue';
import RoleDataScopeFields from './components/RoleDataScopeFields.vue';
import {
  collectRoleExpandableIds,
  collectRoleNodeIds,
  expandedIdsForRoleSelection,
  filterRoleResourceTree,
  roleSelectionBreakdown,
  selectableRoleIds,
  toggleRoleSelection,
} from './roleTree';

defineOptions({ name: 'RoleView' });

const { rows, total, loading, error, pageNum, pageSize, load, applyFilters, changeSort } =
  useTable<Role>({
    fetchData: getRolePage,
  });
const keyword = ref('');
const status = ref('');
const dialogOpen = ref(false);
const saving = ref(false);
const editingId = ref<string | null>(null);
const detailLoading = ref(false);
const detailReady = ref(true);
const scopeReady = ref(false);
const formError = ref('');
let editRequest = 0;
const scopeLabels: Record<string, string> = {
  ALL: '当前租户全部',
  SELF: '本人',
  DEPT: '主部门',
  DEPT_TREE: '主部门及子部门',
  CUSTOM: '指定组织与部门',
};

const assignOpen = ref(false);
const assigning = ref(false);
const assigningRoleId = ref<string | null>(null);
const assignLoading = ref(false);
const assignError = ref('');
const previewError = ref('');
const previewing = ref(false);
const resourceTree = ref<Resource[]>([]);
const selectedResourceIds = ref<string[]>([]);
const expandedIds = ref<string[]>([]);
const linked = ref(true);
const diff = ref<RoleDiff | null>(null);
let previewTimer: number | undefined;
let previewSeq = 0;

const resourceTreeNodes = computed(() => filterRoleResourceTree(resourceTree.value));
const selectedStats = computed(() =>
  roleSelectionBreakdown(resourceTreeNodes.value, selectedResourceIds.value),
);
const resourceNames = computed(() => {
  const map = new Map<string, string>();
  const walk = (nodes: Resource[]) => {
    for (const node of nodes) {
      map.set(node.id, node.resourceName);
      if (node.children?.length) walk(node.children);
    }
  };
  walk(resourceTreeNodes.value);
  return map;
});

function emptyForm() {
  return {
    roleCode: '',
    roleName: '',
    dataScope: 'SELF',
    scopeOrganizationIds: [] as string[],
    scopeDepartmentIds: [] as string[],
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

function openCreate() {
  editRequest++;
  formError.value = '';
  detailLoading.value = false;
  detailReady.value = true;
  editingId.value = null;
  Object.assign(form, emptyForm());
  dialogOpen.value = true;
}

async function openEdit(row: Role) {
  const current = ++editRequest;
  editingId.value = row.id;
  formError.value = '';
  detailLoading.value = true;
  detailReady.value = false;
  Object.assign(form, emptyForm(), row);
  dialogOpen.value = true;
  try {
    const detail = await getRole(row.id);
    if (current !== editRequest || !dialogOpen.value) return;
    Object.assign(form, detail, {
      scopeOrganizationIds: [...(detail.scopeOrganizationIds ?? [])],
      scopeDepartmentIds: [...(detail.scopeDepartmentIds ?? [])],
    });
    detailReady.value = true;
  } catch (cause) {
    if (current === editRequest)
      formError.value = cause instanceof Error ? cause.message : '角色详情加载失败，请关闭后重试';
  } finally {
    if (current === editRequest) detailLoading.value = false;
  }
}

watch(dialogOpen, (value) => {
  if (!value) editRequest++;
});

async function save() {
  if (
    saving.value ||
    detailLoading.value ||
    !detailReady.value ||
    (form.dataScope === 'CUSTOM' && !scopeReady.value)
  )
    return;
  formError.value = '';
  if (
    !form.roleName.trim() ||
    form.roleName.length > 64 ||
    (!editingId.value && !/^[A-Z][A-Z0-9_]{2,63}$/.test(form.roleCode))
  ) {
    formError.value = '请输入有效角色名称与编码。编码为大写字母开头、3 至 64 位字母数字或下划线。';
    return;
  }
  const custom = {
    scopeOrganizationIds: form.dataScope === 'CUSTOM' ? [...form.scopeOrganizationIds] : [],
    scopeDepartmentIds: form.dataScope === 'CUSTOM' ? [...form.scopeDepartmentIds] : [],
  };
  saving.value = true;
  try {
    if (editingId.value) {
      await updateRole({
        id: editingId.value,
        roleName: form.roleName,
        dataScope: form.dataScope,
        ...custom,
        status: form.status,
      });
      toast('角色已更新', { type: 'success' });
    } else {
      await createRole({
        roleCode: form.roleCode,
        roleName: form.roleName,
        dataScope: form.dataScope,
        ...custom,
      });
      toast('角色已创建', { type: 'success' });
    }
    dialogOpen.value = false;
    await load();
  } catch (cause) {
    formError.value = cause instanceof Error ? cause.message : '角色保存失败，请重试';
  } finally {
    saving.value = false;
  }
}

function clearPreviewTimer() {
  if (previewTimer !== undefined) {
    window.clearTimeout(previewTimer);
    previewTimer = undefined;
  }
}

function closeAssign() {
  assignOpen.value = false;
  clearPreviewTimer();
  previewSeq++;
}

async function openAssign(row: Role) {
  assigningRoleId.value = row.id;
  assignOpen.value = true;
  assignLoading.value = true;
  assignError.value = '';
  previewError.value = '';
  diff.value = null;
  linked.value = true;
  expandedIds.value = [];
  selectedResourceIds.value = [];
  resourceTree.value = [];
  clearPreviewTimer();
  try {
    const [detail, tree] = await Promise.all([getRole(row.id), getMenuTree()]);
    resourceTree.value = tree;
    const treeNodes = filterRoleResourceTree(tree);
    const selected = selectableRoleIds(treeNodes, detail.resourceIds ?? []);
    selectedResourceIds.value = selected;
    expandedIds.value = expandedIdsForRoleSelection(treeNodes, selected);
  } catch (error) {
    assignError.value = error instanceof Error ? error.message : '资源树加载失败';
  } finally {
    assignLoading.value = false;
  }
}

async function preview() {
  if (!assigningRoleId.value) return;
  const seq = ++previewSeq;
  previewing.value = true;
  previewError.value = '';
  try {
    const result = await previewRoleResources(assigningRoleId.value, selectedResourceIds.value);
    if (seq === previewSeq) diff.value = result;
  } catch (error) {
    if (seq === previewSeq) {
      previewError.value = error instanceof Error ? error.message : '差集预览失败';
    }
  } finally {
    if (seq === previewSeq) previewing.value = false;
  }
}

watch(selectedResourceIds, () => {
  if (!assignOpen.value || !assigningRoleId.value || assignLoading.value) return;
  clearPreviewTimer();
  previewTimer = window.setTimeout(() => {
    void preview();
  }, 250);
});

function toggleAssignResource(id: string) {
  selectedResourceIds.value = toggleRoleSelection(
    resourceTreeNodes.value,
    selectedResourceIds.value,
    id,
    linked.value,
  );
}

function toggleExpand(id: string) {
  const next = new Set(expandedIds.value);
  if (next.has(id)) next.delete(id);
  else next.add(id);
  expandedIds.value = [...next];
}

function expandAll() {
  expandedIds.value = collectRoleExpandableIds(resourceTreeNodes.value);
}

function collapseAll() {
  expandedIds.value = [];
}

function selectAll() {
  selectedResourceIds.value = collectRoleNodeIds(resourceTreeNodes.value);
}

function invertSelection() {
  const selected = new Set(selectedResourceIds.value);
  selectedResourceIds.value = collectRoleNodeIds(resourceTreeNodes.value).filter(
    (id) => !selected.has(id),
  );
}

function summarizeIds(ids: string[]) {
  const names = ids.map((id) => resourceNames.value.get(id) ?? id);
  return names.length > 6
    ? `${names.slice(0, 6).join('、')} 等 ${names.length} 项`
    : names.join('、');
}

async function saveAssign() {
  if (!assigningRoleId.value) return;
  assigning.value = true;
  assignError.value = '';
  clearPreviewTimer();
  try {
    await assignRoleResources(assigningRoleId.value, selectedResourceIds.value);
    toast('资源授权已保存', { type: 'success' });
    closeAssign();
    await load();
  } catch (error) {
    assignError.value = error instanceof Error ? error.message : '保存授权失败';
  } finally {
    assigning.value = false;
  }
}

async function remove(row: Role) {
  if (row.protectedRole) return;
  if (!window.confirm(`确认删除角色「${row.roleName}」？`)) return;
  try {
    await deleteRole(row.id);
    toast('角色已删除', { type: 'success' });
    await load();
  } catch (error) {
    toast(error instanceof Error ? error.message : '删除失败', { type: 'error' });
  }
}

onMounted(() => {
  void load().catch(() => undefined);
});
onBeforeUnmount(clearPreviewTimer);
</script>

<template>
  <div class="role-page">
    <LxPageHeader subtitle="维护角色、数据范围与资源授权。" title="角色管理">
      <template #actions>
        <LxButton v-perm="'system:role:create'" variant="primary" @click="openCreate"
          >新建角色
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
      @search="applyFilters({ keyword, status })"
    >
      <LxInput v-model="keyword" aria-label="角色关键字" placeholder="角色编码或名称" />
      <LxSelect
        v-model="status"
        :options="[
          { value: '', label: '全部' },
          { value: 'ACTIVE', label: '启用' },
          { value: 'DISABLED', label: '停用' },
        ]"
        label="角色状态"
      />
    </LxFilterBar>

    <div v-if="error" class="page-error" role="alert">
      <span>角色列表加载失败，请重试。</span>
      <LxButton size="sm" variant="secondary" @click="load">重新加载</LxButton>
    </div>

    <LxDataTable
      :columns="columns"
      :loading="loading"
      :row-key="(row: Role) => row.id"
      :rows="rows"
      density="compact"
      label="角色列表"
      @sort-change="changeSort"
    >
      <template #dataScope="{ row }">
        <span class="scope-tag">
          {{ scopeLabels[row.dataScope] ?? '未知范围' }}
        </span>
      </template>
      <template #status="{ row }">
        <LxStatusTag :status="row.status" />
      </template>
      <template #actions="{ row }">
        <div class="table-actions">
          <LxButton v-perm="'system:role:update'" size="sm" variant="ghost" @click="openEdit(row)"
            >编辑
          </LxButton>
          <LxButton v-perm="'system:role:assign'" size="sm" variant="ghost" @click="openAssign(row)"
            >资源授权
          </LxButton>
          <LxButton
            v-perm="'system:role:delete'"
            :disabled="row.protectedRole"
            size="sm"
            variant="danger"
            @click="remove(row)"
            >删除
          </LxButton>
        </div>
      </template>
    </LxDataTable>
    <LxPagination v-model:page="pageNum" v-model:size="pageSize" :total="total" @change="load" />

    <LxDialog
      v-model:open="dialogOpen"
      :dismissible="!saving"
      :title="editingId ? '编辑角色' : '新建角色'"
      width="560px"
    >
      <div v-if="formError" class="form-error" role="alert">{{ formError }}</div>
      <p v-if="detailLoading" role="status">正在加载角色数据范围…</p>
      <form class="form-grid" @submit.prevent="save">
        <label
          >角色编码
          <LxInput v-model="form.roleCode" :disabled="!!editingId" />
        </label>
        <label
          >角色名称
          <LxInput v-model="form.roleName" />
        </label>
        <label
          >数据范围
          <LxSelect
            v-model="form.dataScope"
            :options="[
              { value: 'SELF', label: '本人' },
              { value: 'DEPT', label: '主部门' },
              { value: 'DEPT_TREE', label: '主部门及子部门' },
              { value: 'ALL', label: '当前租户全部' },
              { value: 'CUSTOM', label: '指定组织与部门' },
            ]"
            label="数据范围"
          />
        </label>
        <RoleDataScopeFields
          v-if="form.dataScope === 'CUSTOM' && !detailLoading && detailReady"
          v-model:departments="form.scopeDepartmentIds"
          v-model:organizations="form.scopeOrganizationIds"
          @ready="scopeReady = $event"
        />
        <p>数据范围仅作用于该角色已获授权的操作。主部门范围不包含兼职部门，全部范围不跨租户。</p>
        <label v-if="editingId"
          >状态
          <LxSelect
            v-model="form.status"
            :options="[
              { value: 'ACTIVE', label: '启用' },
              { value: 'DISABLED', label: '停用' },
            ]"
            label="角色状态"
          />
        </label>
      </form>
      <template #footer>
        <LxButton variant="ghost" @click="dialogOpen = false">取消</LxButton>
        <LxButton
          :disabled="detailLoading || !detailReady || (form.dataScope === 'CUSTOM' && !scopeReady)"
          :loading="saving"
          variant="primary"
          @click="save"
          >保存
        </LxButton>
      </template>
    </LxDialog>

    <LxDialog
      v-model:open="assignOpen"
      description="勾选资源目录、菜单、按钮与接口；节点联动可级联勾选，保存时由服务端写时展开。"
      title="资源授权"
      width="820px"
      @update:open="
        (value) => {
          if (!value) closeAssign();
        }
      "
    >
      <div class="assign-dialog">
        <div v-if="assignError" class="form-error" role="alert">{{ assignError }}</div>
        <div class="assign-toolbar">
          <span class="assign-toolbar__hint"
            >默认展开目录、折叠菜单；可逐级展开或使用“展开全部”。</span
          >
          <div class="assign-toolbar__actions">
            <LxButton size="sm" variant="ghost" @click="expandAll">展开全部</LxButton>
            <LxButton size="sm" variant="ghost" @click="collapseAll">收起全部</LxButton>
            <span aria-hidden="true" class="assign-toolbar__divider" />
            <label class="linkage-switch">
              <LxSwitch v-model="linked" label="节点联动" />
              <span>节点联动</span>
            </label>
            <LxButton size="sm" variant="secondary" @click="selectAll">全选</LxButton>
            <LxButton size="sm" variant="secondary" @click="invertSelection">反选</LxButton>
          </div>
        </div>

        <div class="assign-tree-shell">
          <div v-if="assignLoading" class="assign-state">正在加载资源树…</div>
          <div v-else-if="resourceTreeNodes.length" class="resource-tree">
            <RoleResourceTree
              :expanded-ids="expandedIds"
              :model-value="selectedResourceIds"
              :nodes="resourceTreeNodes"
              @toggle="toggleAssignResource"
              @toggle-expand="toggleExpand"
            />
          </div>
          <div v-else class="assign-state">暂无可授权资源</div>
          <footer class="assign-footer">
            <span>
              已选 {{ selectedStats.total }} 个资源 · 目录/菜单 {{ selectedStats.menu }} · 按钮
              {{ selectedStats.button }} · 接口 {{ selectedStats.api }}
            </span>
            <span class="assign-footer__hint">保存时按服务端展开规则写入授权快照</span>
          </footer>
        </div>

        <section aria-label="授权差集预览" class="diff-panel">
          <header class="diff-panel__header">
            <div class="diff-panel__title">
              <strong>授权差集预览</strong>
              <span class="muted">与已保存授权对比</span>
            </div>
            <LxButton :loading="previewing" size="sm" variant="secondary" @click="preview"
              >预览差集
            </LxButton>
          </header>
          <template v-if="diff">
            <p
              :class="{ 'is-unchanged': diff.added.length === 0 && diff.removed.length === 0 }"
              class="diff-summary"
            >
              新增 {{ diff.added.length }} 项，移除 {{ diff.removed.length }} 项，保存后共
              {{ diff.total }} 项。
            </p>
            <p v-if="diff.added.length" class="diff-line diff-line--added">
              <span class="diff-tag">新增</span>{{ summarizeIds(diff.added) }}
            </p>
            <p v-if="diff.removed.length" class="diff-line diff-line--removed">
              <span class="diff-tag">移除</span>{{ summarizeIds(diff.removed) }}
            </p>
            <p v-if="diff.added.length === 0 && diff.removed.length === 0" class="diff-line">
              当前选择与已保存授权一致。
            </p>
          </template>
          <p v-else class="diff-empty">切换勾选后会自动预览差集，也可以点击“预览差集”。</p>
          <p v-if="previewError" class="form-error" role="alert">{{ previewError }}</p>
        </section>
      </div>
      <template #footer>
        <LxButton variant="ghost" @click="closeAssign">取消</LxButton>
        <LxButton
          :disabled="assignLoading"
          :loading="assigning"
          variant="primary"
          @click="saveAssign"
          >保存授权
        </LxButton>
      </template>
    </LxDialog>
  </div>
</template>

<style lang="scss" scoped>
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

.assign-dialog {
  display: grid;
  gap: var(--c-s4);
}

.form-error {
  padding: var(--c-s2) var(--c-s3);
  border: 1px solid var(--c-danger-fg);
  border-radius: var(--c-r-sm);
  background: var(--c-danger-bg);
  color: var(--c-danger-fg);
  font-size: var(--c-text-sm);
}

.assign-toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: var(--c-s2);
  color: var(--c-ink-600);
  font-size: var(--c-text-sm);

  &__hint {
    flex: 1 1 auto;
  }

  &__actions {
    display: flex;
    align-items: center;
    flex-wrap: wrap;
    gap: var(--c-s1);
  }

  &__divider {
    width: 1px;
    height: 18px;
    margin: 0 var(--c-s1);
    background: var(--c-line);
  }
}

.linkage-switch {
  display: inline-flex;
  align-items: center;
  gap: var(--c-s2);
  color: var(--c-ink-600);
  font-size: var(--c-text-sm);
  cursor: pointer;
}

.assign-tree-shell {
  display: grid;
  overflow: hidden;
  border: 1px solid var(--c-line);
  border-radius: var(--c-r-md);
  background: var(--c-paper);
}

.resource-tree {
  max-height: 360px;
  padding: var(--c-s3);
  overflow-y: auto;
}

.assign-state {
  display: grid;
  min-height: 140px;
  padding: var(--c-s4);
  place-items: center;
  color: var(--c-ink-500);
  font-size: var(--c-text-sm);
}

.assign-footer {
  display: flex;
  padding: var(--c-s2) var(--c-s4);
  justify-content: space-between;
  flex-wrap: wrap;
  gap: var(--c-s2);
  border-top: 1px solid var(--c-line);
  background: var(--c-sunken);
  color: var(--c-ink-500);
  font-size: var(--c-text-sm);

  &__hint {
    color: var(--c-ink-400);
  }
}

.diff-panel {
  display: grid;
  gap: var(--c-s2);
  padding: var(--c-s3) var(--c-s4);
  border: 1px solid var(--c-line);
  border-radius: var(--c-r-md);
  background: var(--c-sunken);

  &__header {
    display: flex;
    align-items: center;
    justify-content: space-between;
    gap: var(--c-s3);
  }

  &__title {
    display: flex;
    align-items: baseline;
    gap: var(--c-s2);
    color: var(--c-ink-900);
    font-size: var(--c-text-sm);
  }
}

.muted {
  color: var(--c-ink-500);
  font-size: var(--c-text-sm);
}

.diff-summary {
  margin: 0;
  color: var(--c-info-fg);
  font-size: var(--c-text-sm);
  font-weight: 500;

  &.is-unchanged {
    color: var(--c-ink-600);
    font-weight: 400;
  }
}

.diff-line {
  margin: 0;
  color: var(--c-ink-600);
  font-size: var(--c-text-sm);
  line-height: 1.5;
  word-break: break-all;

  &--added .diff-tag {
    background: var(--c-success-bg);
    color: var(--c-success-fg);
  }

  &--removed .diff-tag {
    background: var(--c-danger-bg);
    color: var(--c-danger-fg);
  }
}

.diff-tag {
  display: inline-flex;
  height: 18px;
  margin-right: var(--c-s2);
  padding: 0 5px;
  align-items: center;
  border-radius: 3px;
  font-size: 10px;
}

.diff-empty {
  margin: 0;
  color: var(--c-ink-500);
  font-size: var(--c-text-sm);
}

@media (max-width: 767px) {
  .form-grid {
    grid-template-columns: minmax(0, 1fr);
  }
}
</style>
