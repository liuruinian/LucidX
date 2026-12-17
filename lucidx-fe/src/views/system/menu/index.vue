<script setup lang="ts">
import { computed, onMounted, ref } from 'vue';
import { createMenu, deleteMenu, getMenuTree, updateMenu } from '@/api/menu';
import LxButton from '@/components/ui/LxButton.vue';
import LxDialog from '@/components/ui/LxDialog.vue';
import LxIcon from '@/components/ui/LxIcon.vue';
import LxInput from '@/components/ui/LxInput.vue';
import LxSelect from '@/components/ui/LxSelect.vue';
import LxStatusTag from '@/components/ui/LxStatusTag.vue';
import { LxDataTable, type LxColumn } from '@/components/data';
import LxPageHeader from '@/components/patterns/LxPageHeader.vue';
import { toast } from '@/composables/useToast';
import type { Resource, ResourceCreateInput, ResourceUpdateInput } from '@/types/system';
import MenuFormDialog from './components/MenuFormDialog.vue';
import type { ResourceFormMode } from './menuForm';
import {
  RESOURCE_SCOPE_LABELS,
  RESOURCE_STATUS_OPTIONS,
  RESOURCE_TYPE_LABELS,
  ROOT_PARENT_ID,
  buildParentOptions,
  collectDefaultExpandedIds,
  collectExpandableIds,
  defaultTypeForParent,
  findPathIds,
  highlightParts,
  resourcePathLabel,
  visibleResourceRows,
  type ResourceFilterState,
  type ResourceRow,
} from './menuTree';

defineOptions({ name: 'MenuView' });

const TYPE_FILTER_OPTIONS = [
  { value: '', label: '全部类型' },
  { value: 'DIR', label: '目录' },
  { value: 'MENU', label: '菜单' },
  { value: 'BUTTON', label: '按钮' },
  { value: 'API', label: '接口' },
];

const STATUS_FILTER_OPTIONS = [{ value: '', label: '全部状态' }, ...RESOURCE_STATUS_OPTIONS];

const TYPE_ICONS: Record<Resource['resourceType'], string> = {
  DIR: 'layers',
  MENU: 'grid',
  BUTTON: 'key',
  API: 'link',
};

const resourceTree = ref<Resource[]>([]);
const loading = ref(false);
const loadError = ref('');
const loadedOnce = ref(false);
const keyword = ref('');
const typeFilter = ref('');
const statusFilter = ref('');
const expandedIds = ref<Set<string>>(new Set());

const filter = computed<ResourceFilterState>(() => ({
  keyword: keyword.value,
  type: typeFilter.value,
  status: statusFilter.value,
}));

const view = computed(() =>
  visibleResourceRows(resourceTree.value, expandedIds.value, filter.value),
);
const tableRows = computed(() => view.value.rows);
const filterActive = computed(() => view.value.filterActive);
const totalCount = computed(() => view.value.totalCount);
const matchedCount = computed(() => view.value.matchedCount);
const expandableIds = computed(() => collectExpandableIds(resourceTree.value));
const allExpanded = computed(
  () =>
    expandableIds.value.length > 0 && expandableIds.value.every((id) => expandedIds.value.has(id)),
);
const parentOptions = computed(() => buildParentOptions(resourceTree.value));

const countText = computed(() =>
  filterActive.value
    ? `符合 ${matchedCount.value} 条 · 共 ${totalCount.value} 个资源`
    : `共 ${totalCount.value} 个资源`,
);

const emptyText = computed(() => {
  if (loadError.value) return '资源加载失败，请点击上方重试';
  if (!resourceTree.value.length) return '暂无资源，点击右上角“新建资源”开始维护';
  return '没有匹配的资源，请调整关键字、类型或状态筛选';
});

const columns: LxColumn<ResourceRow>[] = [
  { id: 'resourceName', header: '资源名称', key: 'resourceName', width: 228, slot: 'name' },
  { id: 'resourceType', header: '类型', key: 'resourceType', width: 72, slot: 'type' },
  { id: 'identity', header: '编码 / 权限标识', width: 232, slot: 'identity' },
  { id: 'target', header: '路由 / 接口', width: 224, slot: 'target' },
  { id: 'scope', header: '范围', key: 'scope', width: 60, slot: 'scope' },
  { id: 'status', header: '状态', key: 'status', width: 78, slot: 'status' },
  { id: 'actions', header: '操作', width: 184, slot: 'actions' },
];

const formOpen = ref(false);
const formMode = ref<ResourceFormMode>('create');
const editingResource = ref<Resource | null>(null);
const createParentId = ref(ROOT_PARENT_ID);
const createResourceType = ref<Resource['resourceType']>('DIR');
const saving = ref(false);
const formServerError = ref('');

const editingParentPath = computed(() =>
  resourcePathLabel(resourceTree.value, editingResource.value?.parentId ?? ROOT_PARENT_ID),
);

const deleteOpen = ref(false);
const deleteTarget = ref<ResourceRow | null>(null);
const deleting = ref(false);
const deleteError = ref('');

async function load(expandParentId?: string) {
  loading.value = true;
  loadError.value = '';
  try {
    const tree = await getMenuTree();
    resourceTree.value = tree;
    if (!loadedOnce.value) {
      expandedIds.value = collectDefaultExpandedIds(tree);
      loadedOnce.value = true;
    }
    if (expandParentId && expandParentId !== ROOT_PARENT_ID) {
      const next = new Set(expandedIds.value);
      for (const id of findPathIds(tree, expandParentId)) next.add(id);
      expandedIds.value = next;
    }
  } catch (error) {
    loadError.value = error instanceof Error ? error.message : '资源树加载失败，请稍后重试';
    toast(loadError.value, { type: 'error' });
  } finally {
    loading.value = false;
  }
}

function toggleExpanded(row: ResourceRow) {
  if (!row.hasChildren || filterActive.value) return;
  const next = new Set(expandedIds.value);
  if (next.has(row.id)) next.delete(row.id);
  else next.add(row.id);
  expandedIds.value = next;
}

function expandAll() {
  if (filterActive.value) return;
  expandedIds.value = new Set(expandableIds.value);
}

function collapseAll() {
  if (filterActive.value) return;
  expandedIds.value = new Set();
}

function resetFilters() {
  keyword.value = '';
  typeFilter.value = '';
  statusFilter.value = '';
}

function openCreate(parentId = ROOT_PARENT_ID) {
  editingResource.value = null;
  createParentId.value = parentId;
  createResourceType.value = defaultTypeForParent(resourceTree.value, parentId);
  formMode.value = 'create';
  formServerError.value = '';
  formOpen.value = true;
}

function openEdit(row: ResourceRow) {
  editingResource.value = row;
  formMode.value = 'edit';
  formServerError.value = '';
  formOpen.value = true;
}

async function handleFormSubmit(payload: ResourceCreateInput | ResourceUpdateInput) {
  saving.value = true;
  formServerError.value = '';
  try {
    if (formMode.value === 'edit' && editingResource.value) {
      await updateMenu(payload as ResourceUpdateInput);
      formOpen.value = false;
      toast('资源已更新', { type: 'success' });
      await load();
    } else {
      const createPayload = payload as ResourceCreateInput;
      await createMenu(createPayload);
      formOpen.value = false;
      toast('资源已创建', { type: 'success' });
      await load(createPayload.parentId);
    }
  } catch (error) {
    formServerError.value = error instanceof Error ? error.message : '保存失败，请稍后重试';
  } finally {
    saving.value = false;
  }
}

function askDelete(row: ResourceRow) {
  if (row.hasChildren) return;
  deleteTarget.value = row;
  deleteError.value = '';
  deleteOpen.value = true;
}

async function confirmDelete() {
  const target = deleteTarget.value;
  if (!target || target.hasChildren) return;
  deleting.value = true;
  deleteError.value = '';
  try {
    await deleteMenu(target.id);
    deleteOpen.value = false;
    toast(`资源「${target.resourceName}」已删除`, { type: 'success' });
    await load();
  } catch (error) {
    const message = error instanceof Error ? error.message : '删除失败，请稍后重试';
    deleteError.value = message;
    toast(message, { type: 'error' });
  } finally {
    deleting.value = false;
  }
}

onMounted(() => load());
</script>

<template>
  <div class="resource-page">
    <LxPageHeader
      title="菜单管理"
      subtitle="维护目录、菜单、按钮与接口，统一管理前后端权限资源树。"
    >
      <template #actions>
        <LxButton v-perm="'system:menu:create'" variant="primary" @click="openCreate()"
          >新建资源</LxButton
        >
      </template>
    </LxPageHeader>

    <div class="resource-toolbar">
      <div class="resource-toolbar__filters">
        <div class="resource-toolbar__search">
          <LxInput
            v-model="keyword"
            placeholder="搜索名称、编码、权限标识或路由"
            aria-label="搜索资源"
            clearable
          />
        </div>
        <LxSelect v-model="typeFilter" label="资源类型" :options="TYPE_FILTER_OPTIONS" />
        <LxSelect v-model="statusFilter" label="资源状态" :options="STATUS_FILTER_OPTIONS" />
        <LxButton v-if="filterActive" variant="ghost" size="sm" @click="resetFilters"
          >重置筛选</LxButton
        >
      </div>
      <div class="resource-toolbar__meta">
        <LxButton
          variant="ghost"
          size="sm"
          :disabled="filterActive || !expandableIds.length || allExpanded"
          :title="filterActive ? '筛选时自动展开匹配路径' : undefined"
          @click="expandAll"
          >展开全部</LxButton
        >
        <LxButton
          variant="ghost"
          size="sm"
          :disabled="filterActive || expandedIds.size === 0"
          :title="filterActive ? '筛选时自动展开匹配路径' : undefined"
          @click="collapseAll"
          >收起全部</LxButton
        >
        <span class="resource-toolbar__count" data-testid="resource-count">{{ countText }}</span>
      </div>
    </div>

    <div v-if="loadError" class="resource-alert" role="alert">
      <span>{{ loadError }}</span>
      <LxButton size="sm" variant="secondary" @click="load()">重试</LxButton>
    </div>

    <LxDataTable
      :rows="tableRows"
      :columns="columns"
      :row-key="(row: ResourceRow) => row.id"
      :loading="loading"
      density="compact"
      :empty-text="emptyText"
      label="资源树"
    >
      <template #name="{ row }">
        <span class="resource-name" :style="{ paddingLeft: `${row.depth * 20}px` }">
          <span
            v-if="row.depth > 0"
            class="resource-guide"
            :style="{ left: `${row.depth * 20 - 10}px` }"
            aria-hidden="true"
          />
          <button
            v-if="row.hasChildren && !filterActive"
            type="button"
            class="resource-tree-toggle"
            :aria-expanded="expandedIds.has(row.id)"
            :aria-label="`${expandedIds.has(row.id) ? '收起' : '展开'} ${row.resourceName}`"
            @click.stop="toggleExpanded(row)"
          >
            <LxIcon :name="expandedIds.has(row.id) ? 'chevronDown' : 'chevronRight'" :size="14" />
          </button>
          <span v-else class="resource-tree-spacer" aria-hidden="true" />
          <button
            v-if="row.hasChildren && !filterActive"
            type="button"
            class="resource-name__button is-interactive"
            @click.stop="toggleExpanded(row)"
          >
            <LxIcon :name="TYPE_ICONS[row.resourceType]" :size="15" />
            <span class="resource-name__text">
              <template
                v-for="(part, index) in highlightParts(row.resourceName, keyword)"
                :key="index"
              >
                <mark v-if="part.match" class="resource-highlight">{{ part.text }}</mark>
                <template v-else>{{ part.text }}</template>
              </template>
            </span>
          </button>
          <span v-else class="resource-name__button">
            <LxIcon :name="TYPE_ICONS[row.resourceType]" :size="15" />
            <span class="resource-name__text">
              <template
                v-for="(part, index) in highlightParts(row.resourceName, keyword)"
                :key="index"
              >
                <mark v-if="part.match" class="resource-highlight">{{ part.text }}</mark>
                <template v-else>{{ part.text }}</template>
              </template>
            </span>
          </span>
          <span v-if="row.visible === false" class="resource-hidden-tag" title="导航中隐藏"
            >隐藏</span
          >
          <span v-if="row.context" class="resource-context-tag" title="因下级命中而保留的路径"
            >路径</span
          >
        </span>
      </template>

      <template #type="{ row }">
        <span class="resource-type-tag" :data-type="row.resourceType">{{
          RESOURCE_TYPE_LABELS[row.resourceType]
        }}</span>
      </template>

      <template #identity="{ row }">
        <div class="resource-identity">
          <span class="resource-identity__code" :title="row.resourceCode">
            <template
              v-for="(part, index) in highlightParts(row.resourceCode, keyword)"
              :key="index"
            >
              <mark v-if="part.match" class="resource-highlight">{{ part.text }}</mark>
              <template v-else>{{ part.text }}</template>
            </template>
          </span>
          <span class="resource-identity__perms" :class="{ 'is-empty': !row.perms }">
            <span class="resource-identity__label">权限</span>
            <span class="resource-identity__value" :title="row.perms || '无权限标识'">
              <template v-if="row.perms">
                <template v-for="(part, index) in highlightParts(row.perms, keyword)" :key="index">
                  <mark v-if="part.match" class="resource-highlight">{{ part.text }}</mark>
                  <template v-else>{{ part.text }}</template>
                </template>
              </template>
              <template v-else>—</template>
            </span>
          </span>
        </div>
      </template>

      <template #target="{ row }">
        <div class="resource-target">
          <template v-if="row.resourceType === 'API'">
            <span class="resource-target__line">
              <span class="resource-method" :data-method="row.httpMethod || undefined">{{
                row.httpMethod || '—'
              }}</span>
              <span class="resource-target__mono" :title="row.apiPattern || '未配置 API 路径'">{{
                row.apiPattern || '—'
              }}</span>
            </span>
          </template>
          <template v-else-if="row.resourceType === 'MENU'">
            <span class="resource-target__mono" :title="row.routePath || '未配置路由'">{{
              row.routePath || '—'
            }}</span>
            <span class="resource-target__sub" :title="row.component || '未配置组件'">{{
              row.component || '未配置组件'
            }}</span>
          </template>
          <template v-else-if="row.resourceType === 'DIR'">
            <span class="resource-target__mono" :title="row.routePath || '未配置路由'">{{
              row.routePath || '—'
            }}</span>
          </template>
          <span v-else class="resource-target__dash">—</span>
        </div>
      </template>

      <template #scope="{ row }">
        <span class="resource-scope">{{ RESOURCE_SCOPE_LABELS[row.scope] }}</span>
      </template>

      <template #status="{ row }">
        <LxStatusTag :status="row.status" />
      </template>

      <template #actions="{ row }">
        <div class="table-actions">
          <LxButton
            v-if="row.resourceType === 'DIR' || row.resourceType === 'MENU'"
            v-perm="'system:menu:create'"
            size="sm"
            variant="ghost"
            @click="openCreate(row.id)"
            >新增下级</LxButton
          >
          <LxButton v-perm="'system:menu:update'" size="sm" variant="ghost" @click="openEdit(row)"
            >编辑</LxButton
          >
          <LxButton
            v-perm="'system:menu:delete'"
            size="sm"
            variant="danger"
            :disabled="row.hasChildren"
            :title="row.hasChildren ? '存在子节点，请先删除或迁移子节点' : undefined"
            :aria-label="
              row.hasChildren ? `删除 ${row.resourceName}（存在子节点，无法删除）` : undefined
            "
            @click="askDelete(row)"
            >删除</LxButton
          >
        </div>
      </template>
    </LxDataTable>

    <MenuFormDialog
      v-model:open="formOpen"
      :mode="formMode"
      :initial="editingResource"
      :initial-parent-id="createParentId"
      :initial-resource-type="createResourceType"
      :parent-options="parentOptions"
      :parent-path="editingParentPath"
      :saving="saving"
      :server-error="formServerError"
      @submit="handleFormSubmit"
    />

    <LxDialog v-model:open="deleteOpen" title="删除资源" width="460px" :dismissible="!deleting">
      <div class="resource-delete">
        <p class="resource-delete__text">
          确认删除资源「<strong>{{ deleteTarget?.resourceName }}</strong
          >」？
        </p>
        <p v-if="deleteTarget" class="resource-delete__meta">
          <span class="resource-delete__code">{{ deleteTarget.resourceCode }}</span>
          <span aria-hidden="true">·</span>
          <span>{{ RESOURCE_TYPE_LABELS[deleteTarget.resourceType] }}</span>
        </p>
        <p class="resource-delete__warning">
          删除后不可恢复，请确认该资源不再被角色授权或菜单导航引用。
        </p>
        <p v-if="deleteError" class="resource-delete__error" role="alert">{{ deleteError }}</p>
      </div>
      <template #footer>
        <LxButton variant="ghost" :disabled="deleting" @click="deleteOpen = false">取消</LxButton>
        <LxButton variant="danger" :loading="deleting" @click="confirmDelete">删除</LxButton>
      </template>
    </LxDialog>
  </div>
</template>

<style scoped lang="scss">
.resource-page {
  display: grid;
  gap: var(--c-s4);
  min-width: 0;
}

.resource-toolbar {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: var(--c-s3);

  &__filters {
    display: flex;
    flex: 1 1 auto;
    flex-wrap: wrap;
    align-items: center;
    gap: var(--c-s3);
    min-width: 0;
  }

  &__search {
    width: min(320px, 100%);
  }

  :deep(.lx-select-trigger) {
    width: 136px;
  }

  &__meta {
    display: flex;
    flex: 0 0 auto;
    flex-wrap: wrap;
    align-items: center;
    gap: var(--c-s2);
  }

  &__count {
    margin-left: var(--c-s2);
    color: var(--c-ink-500);
    font-size: var(--c-text-sm);
    font-variant-numeric: tabular-nums;
    white-space: nowrap;
  }
}

.resource-alert {
  display: flex;
  padding: var(--c-s2) var(--c-s3);
  align-items: center;
  justify-content: space-between;
  gap: var(--c-s3);
  border: 1px solid var(--c-danger-fg);
  border-radius: var(--c-r-sm);
  background: var(--c-danger-bg);
  color: var(--c-danger-fg);
  font-size: var(--c-text-sm);
  line-height: var(--c-lh-snug);
}

.resource-name {
  position: relative;
  display: inline-flex;
  align-items: center;
  gap: var(--c-s1);
  color: var(--c-ink-900);
  font-weight: 500;
}

.resource-guide {
  position: absolute;
  top: -12px;
  bottom: -12px;
  width: 1px;
  background: var(--c-line);
  pointer-events: none;
}

.resource-tree-toggle,
.resource-tree-spacer {
  display: grid;
  width: 20px;
  height: 20px;
  flex-shrink: 0;
  place-items: center;
}

.resource-tree-toggle {
  padding: 0;
  border: 0;
  border-radius: var(--c-r-xs);
  background: transparent;
  color: var(--c-ink-500);
  cursor: pointer;

  &:hover {
    background: var(--c-hover);
    color: var(--c-ink-900);
  }

  &:focus-visible {
    outline: 2px solid var(--c-brand-500);
    outline-offset: 1px;
  }
}

.resource-name__button {
  display: inline-flex;
  padding: 0;
  align-items: center;
  gap: var(--c-s2);
  border: 0;
  background: transparent;
  color: inherit;
  font: inherit;
  text-align: left;

  > svg {
    color: var(--c-ink-400);
  }

  &.is-interactive {
    cursor: pointer;
  }

  &.is-interactive:focus-visible {
    outline: 2px solid var(--c-brand-500);
    outline-offset: 2px;
    border-radius: var(--c-r-xs);
  }
}

.resource-name__text {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.resource-highlight {
  padding: 0 1px;
  border-radius: 2px;
  background: var(--c-warning-bg);
  color: inherit;
}

.resource-hidden-tag,
.resource-context-tag {
  display: inline-flex;
  height: 20px;
  padding: 0 6px;
  align-items: center;
  border-radius: 4px;
  background: var(--c-sunken);
  color: var(--c-ink-500);
  font-size: var(--c-text-xs);
  font-weight: 400;
  white-space: nowrap;
}

.resource-context-tag {
  background: var(--c-info-bg);
  color: var(--c-info-fg);
}

.resource-type-tag {
  display: inline-flex;
  height: 22px;
  padding: 0 7px;
  align-items: center;
  border: 1px solid var(--c-line);
  border-radius: 4px;
  background: var(--c-paper);
  color: var(--c-ink-600);
  font-size: var(--c-text-sm);

  &[data-type='DIR'] {
    background: var(--c-sunken);
    color: var(--c-ink-700);
  }
}

.resource-identity {
  display: grid;
  gap: 2px;
  min-width: 0;
  line-height: 1.35;

  &__code,
  &__value {
    overflow: hidden;
    font-family: var(--c-font-mono);
    font-size: var(--c-text-sm);
    text-overflow: ellipsis;
    white-space: nowrap;
  }

  &__code {
    color: var(--c-ink-900);
  }

  &__perms {
    display: flex;
    align-items: center;
    gap: 5px;
    min-width: 0;
    color: var(--c-ink-500);
    font-size: var(--c-text-sm);

    &.is-empty {
      color: var(--c-ink-400);
    }
  }

  &__label {
    flex-shrink: 0;
    color: var(--c-ink-400);
    font-family: var(--c-font-ui);
    font-size: var(--c-text-xs);
  }
}

.resource-target {
  display: grid;
  gap: 2px;
  min-width: 0;
  line-height: 1.35;

  &__line {
    display: flex;
    align-items: center;
    gap: 6px;
    min-width: 0;
  }

  &__mono {
    overflow: hidden;
    color: var(--c-ink-700);
    font-family: var(--c-font-mono);
    font-size: var(--c-text-sm);
    text-overflow: ellipsis;
    white-space: nowrap;
  }

  &__sub {
    overflow: hidden;
    color: var(--c-ink-500);
    font-family: var(--c-font-mono);
    font-size: var(--c-text-xs);
    text-overflow: ellipsis;
    white-space: nowrap;
  }

  &__dash {
    color: var(--c-ink-400);
  }
}

.resource-method {
  display: inline-flex;
  height: 18px;
  padding: 0 5px;
  flex-shrink: 0;
  align-items: center;
  border-radius: 3px;
  background: var(--c-sunken);
  color: var(--c-ink-600);
  font-family: var(--c-font-mono);
  font-size: var(--c-text-xs);
  font-weight: 600;

  &[data-method='GET'] {
    background: var(--c-info-bg);
    color: var(--c-info-fg);
  }

  &[data-method='POST'] {
    background: var(--c-success-bg);
    color: var(--c-success-fg);
  }

  &[data-method='PUT'],
  &[data-method='PATCH'] {
    background: var(--c-warning-bg);
    color: var(--c-warning-fg);
  }

  &[data-method='DELETE'] {
    background: var(--c-danger-bg);
    color: var(--c-danger-fg);
  }
}

.resource-scope {
  color: var(--c-ink-600);
  font-size: var(--c-text-md);
}

.table-actions {
  display: flex;
  gap: var(--c-s1);
}

.resource-delete {
  display: grid;
  gap: var(--c-s3);

  &__text {
    margin: 0;
    color: var(--c-ink-700);
    line-height: var(--c-lh-snug);

    strong {
      color: var(--c-ink-900);
      font-weight: 600;
    }
  }

  &__meta {
    display: flex;
    margin: 0;
    align-items: center;
    gap: var(--c-s2);
    color: var(--c-ink-500);
    font-size: var(--c-text-sm);
  }

  &__code {
    font-family: var(--c-font-mono);
  }

  &__warning {
    margin: 0;
    padding: var(--c-s2) var(--c-s3);
    border-radius: var(--c-r-sm);
    background: var(--c-warning-bg);
    color: var(--c-warning-fg);
    font-size: var(--c-text-sm);
    line-height: var(--c-lh-snug);
  }

  &__error {
    margin: 0;
    padding: var(--c-s2) var(--c-s3);
    border-radius: var(--c-r-sm);
    background: var(--c-danger-bg);
    color: var(--c-danger-fg);
    font-size: var(--c-text-sm);
    line-height: var(--c-lh-snug);
  }
}

@media (max-width: 767px) {
  .resource-toolbar {
    align-items: stretch;

    &__filters,
    &__meta {
      width: 100%;
      flex-basis: 100%;
    }

    &__search {
      width: 100%;
    }

    &__count {
      margin-left: auto;
    }
  }
}
</style>
