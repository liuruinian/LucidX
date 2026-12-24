<script lang="ts" setup>
import { isAxiosError } from 'axios';
import { computed, nextTick, onMounted, ref, watch } from 'vue';
import { useRouter } from 'vue-router';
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
import { occupiedMenuRoutes, routeKey, type ResourceFormMode } from './menuForm';
import {
  RESOURCE_SCOPE_LABELS,
  RESOURCE_STATUS_OPTIONS,
  RESOURCE_TYPE_LABELS,
  ROOT_PARENT_ID,
  buildParentOptions,
  collectDefaultExpandedIds,
  collectExpandableIds,
  findPathIds,
  findResourceById,
  isResourceFilterActive,
  resourcePathLabel,
  visibleResourceRows,
  type ResourceFilterState,
  type ResourceRow,
} from './menuTree';
import ResourceHighlight from './components/ResourceHighlight.vue';
import { useMenuNavigation } from './useMenuNavigation';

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

const router = useRouter();
const { navigationFailed, refreshingNavigation, refreshNavigation } = useMenuNavigation();
const table = ref<{
  getScrollElement: () => HTMLElement | undefined;
  getBodyElement: () => HTMLTableSectionElement | undefined;
}>();
const resourceTree = ref<Resource[]>([]);
const loading = ref(false);
const loadError = ref('');
const loadedOnce = ref(false);
const keyword = ref('');
const typeFilter = ref('');
const statusFilter = ref('');
const expandedIds = ref<Set<string>>(new Set());
const savedId = ref('');
const savedOutsideFilter = ref<Resource>();
let scrollBeforeFilter = 0;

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

watch(filter, (current, previous) => {
  const scroll = table.value?.getScrollElement();
  if (!scroll) return;
  if (!isResourceFilterActive(previous)) scrollBeforeFilter = scroll.scrollTop;
  savedOutsideFilter.value = undefined;
  const top = isResourceFilterActive(current) ? 0 : scrollBeforeFilter;
  void nextTick(() => {
    scroll.scrollTop = top;
  });
});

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
  { id: 'resourceName', header: '资源名称', key: 'resourceName', width: 212, slot: 'name' },
  { id: 'resourceType', header: '类型', key: 'resourceType', width: 62, slot: 'type' },
  { id: 'identity', header: '编码 / 权限标识', width: 214, slot: 'identity' },
  { id: 'target', header: '路由 / 接口', width: 196, slot: 'target' },
  { id: 'scope', header: '范围', key: 'scope', width: 56, slot: 'scope' },
  { id: 'status', header: '状态', key: 'status', width: 69, slot: 'status' },
  { id: 'actions', header: '操作', width: 178, slot: 'actions' },
];

const formOpen = ref(false);
const formMode = ref<ResourceFormMode>('create');
const editingResource = ref<Resource | null>(null);
const createParentId = ref(ROOT_PARENT_ID);
const saving = ref(false);
const formServerError = ref('');

const occupiedRoutes = computed(() => {
  const paths = occupiedMenuRoutes(resourceTree.value, editingResource.value?.id);
  for (const route of router.getRoutes()) {
    if (!route.meta.resourceCode) paths.set(routeKey(route.path), '系统保留页面');
  }
  return paths;
});

const editingParentPath = computed(() =>
  resourcePathLabel(resourceTree.value, editingResource.value?.parentId ?? ROOT_PARENT_ID),
);

const deleteOpen = ref(false);
const deleteTarget = ref<ResourceRow | null>(null);
const deleting = ref(false);
const deleteError = ref('');

const busy = computed(
  () => loading.value || saving.value || deleting.value || refreshingNavigation.value,
);
const revisionReady = computed(
  () => loadedOnce.value && !loadError.value && resourceTreeHasRevision(resourceTree.value),
);
const readonlyTree = computed(
  () => busy.value || !loadedOnce.value || Boolean(loadError.value) || !revisionReady.value,
);

function resourceTreeHasRevision(nodes: Resource[]): boolean {
  return nodes.every(
    (node) =>
      Boolean(node.revision) && (!node.children?.length || resourceTreeHasRevision(node.children)),
  );
}

async function locateResource(id: string) {
  const path = findPathIds(resourceTree.value, id);
  if (!path.length) return;
  expandedIds.value = new Set([...expandedIds.value, ...path.slice(0, -1)]);
  await nextTick();
  const index = tableRows.value.findIndex((row) => row.id === id);
  const target = table.value?.getBodyElement()?.rows[index];
  if (!target) return;
  target.scrollIntoView?.({ block: 'nearest', inline: 'nearest' });
  target.querySelector<HTMLElement>('.resource-name')?.focus({ preventScroll: true });
}

async function revealResource(id: string) {
  resetFilters();
  await nextTick();
  await locateResource(id);
}

async function load() {
  if (loading.value) return;
  loading.value = true;
  loadError.value = '';
  try {
    const tree = await getMenuTree();
    resourceTree.value = tree;
    if (!loadedOnce.value) {
      expandedIds.value = collectDefaultExpandedIds(tree);
      loadedOnce.value = true;
    } else {
      expandedIds.value = new Set(expandableIds.value.filter((id) => expandedIds.value.has(id)));
    }
    if (savedId.value) {
      const id = savedId.value;
      savedId.value = '';
      if (filterActive.value && !tableRows.value.some((row) => row.id === id && row.matched)) {
        savedOutsideFilter.value = findResourceById(tree, id);
      } else {
        await locateResource(id);
      }
    }
  } catch (error) {
    loadError.value =
      isAxiosError(error) || !(error instanceof Error)
        ? '未能读取资源树，请检查网络连接后重试。'
        : error.message;
  } finally {
    loading.value = false;
  }
}

function writeError(error: unknown, operation: string) {
  if (isAxiosError(error) || !(error instanceof Error)) {
    return `未能确认${operation}结果，请先刷新资源树核对，避免重复提交。`;
  }
  return error.message;
}

async function refreshAfterChange(type: Resource['resourceType'], id = '') {
  savedId.value = id;
  savedOutsideFilter.value = undefined;
  await Promise.all([load(), type === 'DIR' || type === 'MENU' ? refreshNavigation() : undefined]);
}

async function refreshPage() {
  if (busy.value) return;
  await Promise.all([load(), refreshNavigation()]);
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
  if (readonlyTree.value) return;
  editingResource.value = null;
  createParentId.value = parentId;
  formMode.value = 'create';
  formServerError.value = '';
  formOpen.value = true;
}

function openEdit(row: ResourceRow) {
  if (readonlyTree.value) return;
  editingResource.value = row;
  formMode.value = 'edit';
  formServerError.value = '';
  formOpen.value = true;
}

async function handleFormSubmit(payload: ResourceCreateInput | ResourceUpdateInput) {
  if (readonlyTree.value || !formOpen.value) return;
  saving.value = true;
  formServerError.value = '';
  try {
    if ('id' in payload && editingResource.value) {
      await updateMenu(payload);
      formOpen.value = false;
      toast('资源已更新', { type: 'success' });
      await refreshAfterChange(editingResource.value.resourceType, payload.id);
    } else if ('resourceType' in payload) {
      const id = await createMenu(payload);
      formOpen.value = false;
      toast('资源已创建', { type: 'success' });
      await refreshAfterChange(payload.resourceType, id);
    }
  } catch (error) {
    formServerError.value = writeError(error, '保存');
  } finally {
    saving.value = false;
  }
}

function askDelete(row: ResourceRow) {
  if (readonlyTree.value || row.hasChildren) return;
  deleteTarget.value = row;
  deleteError.value = '';
  deleteOpen.value = true;
}

async function confirmDelete() {
  const target = deleteTarget.value;
  if (readonlyTree.value || !deleteOpen.value || !target || target.hasChildren) return;
  deleting.value = true;
  deleteError.value = '';
  try {
    await deleteMenu(target.id, target.revision);
    deleteOpen.value = false;
    toast(`资源「${target.resourceName}」已删除`, { type: 'success' });
    await refreshAfterChange(target.resourceType);
  } catch (error) {
    deleteError.value = writeError(error, '删除');
  } finally {
    deleting.value = false;
  }
}

onMounted(() => load());
</script>

<template>
  <div class="resource-page">
    <LxPageHeader subtitle="维护目录、菜单、按钮与接口资源，配置导航和权限。" title="菜单管理">
      <template #actions>
        <LxButton
          :disabled="busy"
          :loading="loading && loadedOnce"
          aria-label="刷新资源树"
          title="刷新资源树和侧栏导航"
          icon-only
          @click="refreshPage"
        >
          <LxIcon name="refresh" :size="16" />
        </LxButton>
        <LxButton
          v-perm="'system:menu:create'"
          :disabled="readonlyTree"
          variant="primary"
          @click="openCreate()"
          >新建资源
        </LxButton>
      </template>
    </LxPageHeader>

    <div class="resource-toolbar">
      <div class="resource-toolbar__filters">
        <div class="resource-toolbar__search">
          <LxInput
            v-model="keyword"
            aria-label="搜索资源"
            clearable
            placeholder="搜索名称、编码、权限、路由或接口"
          />
        </div>
        <LxSelect v-model="typeFilter" :options="TYPE_FILTER_OPTIONS" label="资源类型" />
        <LxSelect v-model="statusFilter" :options="STATUS_FILTER_OPTIONS" label="资源状态" />
        <LxButton v-if="filterActive" size="sm" variant="ghost" @click="resetFilters"
          >重置筛选
        </LxButton>
      </div>
      <div class="resource-toolbar__meta">
        <span v-if="filterActive && matchedCount" class="resource-toolbar__hint"
          >点击名称可在树中定位</span
        >
        <LxButton
          v-if="!filterActive"
          :disabled="!expandableIds.length || allExpanded"
          size="sm"
          variant="ghost"
          @click="expandAll"
          >展开全部
        </LxButton>
        <LxButton
          v-if="!filterActive"
          :disabled="expandedIds.size === 0"
          size="sm"
          variant="ghost"
          @click="collapseAll"
          >收起全部
        </LxButton>
        <span class="resource-toolbar__count" data-testid="resource-count" aria-live="polite">{{
          countText
        }}</span>
      </div>
    </div>

    <div v-if="loadError" class="resource-alert" role="alert">
      <span>{{ loadedOnce ? '列表未更新，已暂停编辑。' : '' }}{{ loadError }}</span>
      <LxButton size="sm" variant="secondary" @click="load()">重试</LxButton>
    </div>
    <div v-else-if="loadedOnce && !revisionReady" class="resource-alert" role="alert">
      <span>资源版本信息缺失，已暂停编辑和删除。请升级服务后刷新页面。</span>
    </div>
    <div v-if="navigationFailed" class="resource-alert" role="alert">
      <span>侧栏导航未更新。请单独重试导航，无需重新提交资源。</span>
      <LxButton size="sm" variant="secondary" :disabled="busy" @click="refreshNavigation"
        >重试导航</LxButton
      >
    </div>
    <div v-if="savedOutsideFilter" class="resource-notice" role="status">
      <span>已保存「{{ savedOutsideFilter.resourceName }}」，当前筛选条件下不显示。</span>
      <LxButton size="sm" variant="secondary" @click="revealResource(savedOutsideFilter.id)"
        >清除筛选并定位</LxButton
      >
    </div>

    <LxDataTable
      ref="table"
      :columns="columns"
      :empty-text="emptyText"
      :loading="loading && !loadedOnce"
      :row-key="(row: ResourceRow) => row.id"
      :rows="tableRows"
      density="compact"
      max-height="var(--resource-table-height, max(300px, 100dvh - 226px))"
      label="资源树"
    >
      <template #name="{ row }">
        <span
          :style="{ paddingLeft: `${row.depth * 20}px` }"
          class="resource-name"
          tabindex="-1"
          :title="row.resourceName"
        >
          <span
            v-if="row.depth > 0"
            :style="{ left: `${row.depth * 20 - 10}px` }"
            aria-hidden="true"
            class="resource-guide"
          />
          <button
            v-if="row.hasChildren && !filterActive"
            :aria-expanded="expandedIds.has(row.id)"
            :aria-label="`${expandedIds.has(row.id) ? '收起' : '展开'} ${row.resourceName}`"
            class="resource-tree-toggle"
            type="button"
            @click.stop="toggleExpanded(row)"
          >
            <LxIcon :name="expandedIds.has(row.id) ? 'chevronDown' : 'chevronRight'" :size="14" />
          </button>
          <span v-else aria-hidden="true" class="resource-tree-spacer" />
          <button
            v-if="filterActive || row.hasChildren"
            :aria-label="filterActive ? `在树中定位 ${row.resourceName}` : undefined"
            :title="filterActive ? '清除筛选并定位到原树' : row.resourceName"
            :class="{ 'is-locator': filterActive }"
            class="resource-name__button is-interactive"
            type="button"
            @click.stop="filterActive ? revealResource(row.id) : toggleExpanded(row)"
          >
            <LxIcon :name="TYPE_ICONS[row.resourceType]" :size="15" />
            <span class="resource-name__text">
              <ResourceHighlight :text="row.resourceName" :keyword="keyword" />
            </span>
          </button>
          <span v-else class="resource-name__button">
            <LxIcon :name="TYPE_ICONS[row.resourceType]" :size="15" />
            <span class="resource-name__text">
              <ResourceHighlight :text="row.resourceName" :keyword="keyword" />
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
        <span :data-type="row.resourceType" class="resource-type-tag">{{
          RESOURCE_TYPE_LABELS[row.resourceType]
        }}</span>
      </template>

      <template #identity="{ row }">
        <div class="resource-identity">
          <span :title="row.resourceCode" class="resource-identity__code">
            <ResourceHighlight :text="row.resourceCode" :keyword="keyword" />
          </span>
          <span :class="{ 'is-empty': !row.perms }" class="resource-identity__perms">
            <span class="resource-identity__label">权限</span>
            <span :title="row.perms || '无权限标识'" class="resource-identity__value">
              <ResourceHighlight v-if="row.perms" :text="row.perms" :keyword="keyword" />
              <template v-else>—</template>
            </span>
          </span>
        </div>
      </template>

      <template #target="{ row }">
        <div class="resource-target">
          <template v-if="row.resourceType === 'API'">
            <span class="resource-target__line">
              <span :data-method="row.httpMethod || undefined" class="resource-method">
                <ResourceHighlight :text="row.httpMethod || '—'" :keyword="keyword" />
              </span>
              <span :title="row.apiPattern || '未配置 API 路径'" class="resource-target__mono">
                <ResourceHighlight :text="row.apiPattern || '—'" :keyword="keyword" />
              </span>
            </span>
          </template>
          <span
            v-else-if="
              row.resourceType === 'MENU' &&
              row.visible === false &&
              !row.routePath &&
              !row.component
            "
            class="resource-target__sub"
            >仅用于授权</span
          >
          <template v-else-if="row.resourceType === 'MENU' || row.resourceType === 'DIR'">
            <span :title="row.routePath || '未配置路由'" class="resource-target__mono">
              <ResourceHighlight :text="row.routePath || '—'" :keyword="keyword" />
            </span>
            <span
              v-if="row.resourceType === 'MENU'"
              :title="row.component || '未配置组件'"
              class="resource-target__sub"
            >
              <ResourceHighlight :text="row.component || '未配置组件'" :keyword="keyword" />
            </span>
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
            :disabled="readonlyTree"
            size="sm"
            variant="ghost"
            @click="openCreate(row.id)"
            >新增下级
          </LxButton>
          <LxButton
            v-perm="'system:menu:update'"
            :disabled="readonlyTree"
            size="sm"
            variant="ghost"
            @click="openEdit(row)"
            >编辑
          </LxButton>
          <LxButton
            v-perm="'system:menu:delete'"
            :aria-label="
              row.hasChildren ? `删除 ${row.resourceName}（存在子节点，无法删除）` : undefined
            "
            :disabled="readonlyTree || row.hasChildren"
            :title="row.hasChildren ? '存在子节点，请先删除下级资源' : undefined"
            size="sm"
            variant="danger"
            @click="askDelete(row)"
            >删除
          </LxButton>
        </div>
      </template>
    </LxDataTable>

    <MenuFormDialog
      v-model:open="formOpen"
      :initial="editingResource"
      :initial-parent-id="createParentId"
      :occupied-routes="occupiedRoutes"
      :mode="formMode"
      :parent-options="parentOptions"
      :parent-path="editingParentPath"
      :saving="saving"
      :server-error="formServerError"
      @clear-error="formServerError = ''"
      @submit="handleFormSubmit"
    />

    <LxDialog v-model:open="deleteOpen" :dismissible="!deleting" title="删除资源" width="460px">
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
          删除后不可恢复。已被角色或产品包引用的资源须先解除关联。
        </p>
        <p v-if="deleteError" class="resource-delete__error" role="alert">{{ deleteError }}</p>
      </div>
      <template #footer>
        <LxButton :disabled="deleting" variant="ghost" @click="deleteOpen = false">取消</LxButton>
        <LxButton :loading="deleting" variant="danger" @click="confirmDelete">删除</LxButton>
      </template>
    </LxDialog>
  </div>
</template>

<style lang="scss" scoped>
.resource-page {
  display: grid;
  container-type: inline-size;
  grid-template-columns: minmax(0, 1fr);
  gap: var(--c-s4);
  min-width: 0;

  :deep(.lx-data-table__table) {
    table-layout: fixed;
  }

  :deep(tr) {
    scroll-margin-top: 46px;
  }

  :deep(th),
  :deep(td) {
    padding: var(--c-s2);
  }

  :deep(tr:has(.resource-name:focus)) {
    background: var(--c-brand-50);
  }

  :deep(.lx-data-table__state) {
    white-space: normal;
  }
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

  &__hint,
  &__count {
    margin-left: var(--c-s2);
    color: var(--c-ink-500);
    font-size: var(--c-text-sm);
    font-variant-numeric: tabular-nums;
    white-space: nowrap;
  }
}

.resource-alert,
.resource-notice {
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

.resource-notice {
  border-color: var(--c-line);
  background: var(--c-info-bg);
  color: var(--c-info-fg);
  overflow-wrap: anywhere;
}

.resource-name {
  position: relative;
  display: inline-flex;
  max-width: 100%;
  outline: none;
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
  min-width: 0;
  padding: 0;
  align-items: center;
  gap: var(--c-s2);
  border: 0;
  background: transparent;
  color: inherit;
  font: inherit;
  text-align: left;

  > svg {
    flex-shrink: 0;
    color: var(--c-ink-400);
  }

  &.is-locator {
    color: var(--c-brand-700);
    text-decoration: underline;
    text-underline-offset: 3px;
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
  overflow-wrap: anywhere;
  white-space: normal;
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

.resource-identity__code:has(mark),
.resource-identity__value:has(mark),
.resource-target__mono:has(mark),
.resource-target__sub:has(mark) {
  white-space: normal;
  overflow-wrap: anywhere;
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

@container (max-width: 986px) {
  .resource-page :deep(.lx-data-table) {
    --resource-table-height: max(300px, 100dvh - 294px);
  }

  .resource-page :deep(.lx-data-table__table) {
    display: block;
    min-width: 0 !important;
  }

  .resource-page :deep(thead) {
    position: absolute;
    width: 1px;
    height: 1px;
    overflow: hidden;
    clip-path: inset(50%);
  }

  .resource-page :deep(tbody) {
    display: block;
  }

  .resource-page :deep(tbody tr) {
    display: grid;
    grid-template-columns: minmax(0, 1fr) auto auto auto minmax(166px, 1fr);
    grid-template-areas:
      'name type scope status actions'
      'code code target target target';
    padding: var(--c-s3);
    align-items: center;
    gap: var(--c-s2);
    border-bottom: 1px solid var(--c-line);
    scroll-margin-top: 0;
  }

  .resource-page :deep(td) {
    min-width: 0;
    height: auto;
    padding: 0;
    border-bottom: 0;
  }

  .resource-page :deep([data-column='resourceName']) {
    grid-area: name;
  }
  .resource-page :deep([data-column='resourceType']) {
    grid-area: type;
  }
  .resource-page :deep([data-column='identity']) {
    grid-area: code;
  }
  .resource-page :deep([data-column='target']) {
    grid-area: target;
  }
  .resource-page :deep([data-column='scope']) {
    grid-area: scope;
  }
  .resource-page :deep([data-column='status']) {
    grid-area: status;
  }
  .resource-page :deep([data-column='actions']) {
    grid-area: actions;
  }
  .resource-page :deep(.lx-data-table__state) {
    grid-column: 1 / -1;
  }

  .resource-toolbar {
    &__filters {
      flex-basis: 100%;
    }

    &__meta {
      width: 100%;
    }

    &__count {
      margin-left: auto;
    }

    &__search {
      flex: 1;
      min-width: 0;
    }
  }

  .table-actions {
    justify-content: flex-end;
  }

  .resource-alert,
  .resource-notice {
    flex-wrap: wrap;
  }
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

@container (max-width: 579px) {
  .resource-page :deep(tbody tr) {
    grid-template-columns: auto auto minmax(0, 1fr) auto;
    grid-template-areas:
      'name name name type'
      'code code code code'
      'target target target target'
      'scope status actions actions';
  }

  .resource-page :deep(.lx-page-header__subtitle) {
    display: none;
  }

  .resource-toolbar {
    align-items: stretch;

    &__filters,
    &__meta {
      width: 100%;
      flex-basis: 100%;
    }

    &__search {
      width: 100%;
      flex: 0 0 100%;
    }

    &__filters,
    &__meta {
      gap: var(--c-s2);
    }

    :deep(.lx-select-trigger) {
      width: auto;
      min-width: 0;
      flex: 1;
    }

    &__hint {
      margin-left: 0;
    }
  }
}
</style>
