<script lang="ts" setup>
import { computed, onMounted, reactive, ref } from 'vue';
import { getMenuTree } from '@/api/menu';
import {
  createPackage,
  deletePackage,
  getPackage,
  getPackagePage,
  previewPackageImpact,
  updatePackage,
} from '@/api/package';
import LxButton from '@/components/ui/LxButton.vue';
import LxDialog from '@/components/ui/LxDialog.vue';
import LxInput from '@/components/ui/LxInput.vue';
import LxSwitch from '@/components/ui/LxSwitch.vue';
import { LxDataTable, type LxColumn } from '@/components/data';
import LxFilterBar from '@/components/data/LxFilterBar.vue';
import LxPagination from '@/components/data/LxPagination.vue';
import LxPageHeader from '@/components/patterns/LxPageHeader.vue';
import { toast } from '@/composables/useToast';
import { useTable } from '@/composables/useTable';
import type {
  ProductPackage,
  ProductPackageImpact,
  ProductPackageUpdateInput,
  Resource,
} from '@/types/system';
import PackageMenuTree from './components/PackageMenuTree.vue';
import {
  collectDefaultExpandedIds,
  collectPackageExpandableIds,
  collectPackageNodeIds,
  expandedIdsForSelection,
  filterPackageTree,
  selectableIdsFromResources,
  selectionBreakdown,
  togglePackageSelection,
} from './packageTree';

defineOptions({ name: 'PackageView' });

const { rows, total, loading, error, pageNum, pageSize, load, applyFilters, changeSort } =
  useTable<ProductPackage>({ fetchData: getPackagePage });

const keyword = ref('');
const treeResources = ref<Resource[]>([]);
const treeLoading = ref(false);
const treeError = ref('');
const packageTree = computed(() => filterPackageTree(treeResources.value));
const selectedStats = computed(() => selectionBreakdown(packageTree.value, form.resourceIds));

const dialogOpen = ref(false);
const editingId = ref<string | null>(null);
const editingTenantCount = ref(0);
const saving = ref(false);
const formError = ref('');
const linked = ref(true);
const expandedIds = ref<string[]>([]);

function emptyForm() {
  return {
    packageCode: '',
    packageName: '',
    remark: '',
    resourceIds: [] as string[],
  };
}

const form = reactive(emptyForm());

const impactOpen = ref(false);
const impactSaving = ref(false);
const impactError = ref('');
const pendingImpact = ref<ProductPackageImpact | null>(null);
const pendingUpdate = ref<ProductPackageUpdateInput | null>(null);

const columns: LxColumn<ProductPackage>[] = [
  { id: 'packageName', header: '产品包名称', key: 'packageName', width: 'medium' },
  { id: 'packageCode', header: '产品包编码', key: 'packageCode', width: 'medium' },
  { id: 'remark', header: '备注', key: 'remark', width: 'wide', value: (row) => row.remark || '—' },
  { id: 'resourceStats', header: '资源统计', width: 'medium', slot: 'resourceStats' },
  { id: 'tenantCount', header: '绑定租户', key: 'tenantCount', width: 'short', align: 'right' },
  { id: 'actions', header: '操作', width: 'wide', slot: 'actions' },
];

function num(value: number | string | null | undefined): number {
  return Number(value ?? 0);
}

let pendingTree: Promise<void> | undefined;
let openRequest = 0;
let initialSelection: string[] = [];

function loadTree() {
  if (treeResources.value.length > 0) {
    return;
  }
  pendingTree ??= fetchTree().finally(() => {
    pendingTree = undefined;
  });
  return pendingTree;
}

async function fetchTree() {
  treeLoading.value = true;
  treeError.value = '';
  try {
    treeResources.value = await getMenuTree();
  } catch {
    treeError.value = '菜单资源加载失败，请重试';
  } finally {
    treeLoading.value = false;
  }
}

function resetForm() {
  Object.assign(form, emptyForm());
  linked.value = true;
  formError.value = '';
  expandedIds.value = [];
}

function applySelection() {
  form.resourceIds = selectableIdsFromResources(packageTree.value, initialSelection);
  expandedIds.value = editingId.value
    ? expandedIdsForSelection(packageTree.value, form.resourceIds)
    : collectDefaultExpandedIds(packageTree.value);
}

async function retryTree() {
  await loadTree();
  applySelection();
}

async function openCreate() {
  const request = ++openRequest;
  initialSelection = [];
  editingId.value = null;
  editingTenantCount.value = 0;
  resetForm();
  await loadTree();
  if (request !== openRequest) {
    return;
  }
  applySelection();
  dialogOpen.value = true;
}

async function openEdit(row: ProductPackage) {
  const request = ++openRequest;
  editingId.value = row.id;
  editingTenantCount.value = num(row.tenantCount);
  resetForm();
  await loadTree();
  let resourceIds = row.resourceIds;
  if (!resourceIds) {
    try {
      resourceIds = (await getPackage(row.id)).resourceIds ?? [];
    } catch {
      toast('产品包详情加载失败', { type: 'error' });
      return;
    }
  }
  if (request !== openRequest) {
    return;
  }
  initialSelection = resourceIds ?? [];
  Object.assign(form, {
    packageCode: row.packageCode,
    packageName: row.packageName,
    remark: row.remark ?? '',
  });
  applySelection();
  dialogOpen.value = true;
}

function toggleExpand(id: string) {
  const next = new Set(expandedIds.value);
  if (next.has(id)) next.delete(id);
  else next.add(id);
  expandedIds.value = [...next];
}

function expandAll() {
  expandedIds.value = collectPackageExpandableIds(packageTree.value);
}

function collapseAll() {
  expandedIds.value = [];
}

function onToggle(id: string) {
  form.resourceIds = togglePackageSelection(packageTree.value, form.resourceIds, id, linked.value);
}

function selectAll() {
  form.resourceIds = collectPackageNodeIds(packageTree.value);
}

function invertSelection() {
  const selected = new Set(form.resourceIds);
  form.resourceIds = collectPackageNodeIds(packageTree.value).filter((id) => !selected.has(id));
}

function validateForm(): string {
  if (!editingId.value) {
    if (!form.packageCode.trim()) return '请填写产品包编码';
    if (!/^[a-z][a-z0-9_-]{1,63}$/.test(form.packageCode.trim())) {
      return '产品包编码需以小写字母开头，仅含小写字母、数字、下划线或中划线，长度 2~64';
    }
  }
  if (!form.packageName.trim()) return '请填写产品包名称';
  if (form.resourceIds.length === 0) return '请至少选择一个资源';
  return '';
}

async function save() {
  if (saving.value || treeLoading.value || treeError.value) {
    return;
  }
  const error = validateForm();
  if (error) {
    formError.value = error;
    return;
  }
  formError.value = '';
  saving.value = true;
  try {
    if (editingId.value) {
      const payload: ProductPackageUpdateInput = {
        id: editingId.value,
        packageName: form.packageName.trim(),
        remark: form.remark.trim(),
        resourceIds: [...form.resourceIds],
      };
      const impact = await previewPackageImpact({
        packageId: editingId.value,
        resourceIds: payload.resourceIds,
      });
      if (editingTenantCount.value > 0 || impact.changed) {
        pendingImpact.value = impact;
        pendingUpdate.value = payload;
        impactError.value = '';
        impactOpen.value = true;
        return;
      }
      await applyUpdate(payload);
    } else {
      await createPackage({
        packageCode: form.packageCode.trim(),
        packageName: form.packageName.trim(),
        remark: form.remark.trim(),
        resourceIds: [...form.resourceIds],
      });
      toast('产品包已创建', { type: 'success' });
      dialogOpen.value = false;
      await load();
    }
  } catch (error) {
    formError.value = error instanceof Error ? error.message : '保存失败';
  } finally {
    saving.value = false;
  }
}

async function applyUpdate(payload: ProductPackageUpdateInput) {
  const result = await updatePackage(payload);
  const suffix =
    num(result.affectedTenants) > 0 ? `，已同步 ${num(result.affectedTenants)} 个租户` : '';
  toast(`产品包已保存${suffix}`, { type: 'success' });
  impactOpen.value = false;
  dialogOpen.value = false;
  await load();
}

async function confirmImpactSave() {
  if (!pendingUpdate.value) return;
  impactSaving.value = true;
  impactError.value = '';
  try {
    await applyUpdate(pendingUpdate.value);
  } catch (error) {
    impactError.value = error instanceof Error ? error.message : '保存失败';
  } finally {
    impactSaving.value = false;
  }
}

async function remove(row: ProductPackage) {
  if (num(row.tenantCount) > 0) return;
  if (!window.confirm(`确认删除产品包「${row.packageName}」？`)) return;
  try {
    await deletePackage(row.id);
    toast('产品包已删除', { type: 'success' });
    await load();
  } catch (error) {
    toast(error instanceof Error ? error.message : '删除失败', { type: 'error' });
  }
}

onMounted(() => {
  void load().catch(() => undefined);
  void loadTree();
});
</script>

<template>
  <div class="package-page">
    <LxPageHeader
      subtitle="维护共享库 SaaS 套餐模板；可勾选目录、菜单、按钮与接口，绑定后自动同步租户权限池。"
      title="产品包管理"
    >
      <template #actions>
        <LxButton v-perm="'system:package:create'" variant="primary" @click="openCreate"
          >新建产品包
        </LxButton>
      </template>
    </LxPageHeader>

    <LxFilterBar
      :loading="loading"
      @reset="
        keyword = '';
        applyFilters({});
      "
      @search="applyFilters({ keyword })"
    >
      <LxInput v-model="keyword" aria-label="产品包关键字" placeholder="产品包名称或编码" />
    </LxFilterBar>

    <div v-if="error" class="page-error" role="alert">
      <span>产品包列表加载失败，请重试。</span>
      <LxButton size="sm" variant="secondary" @click="load">重新加载</LxButton>
    </div>

    <LxDataTable
      :columns="columns"
      :loading="loading"
      :row-key="(row: ProductPackage) => row.id"
      :rows="rows"
      density="compact"
      label="产品包列表"
      @sort-change="changeSort"
    >
      <template #resourceStats="{ row }">
        <span class="resource-stats">
          {{ num(row.menuCount) }} 菜单 · {{ num(row.buttonCount) }} 按钮 ·
          {{ num(row.apiCount) }} 接口
        </span>
      </template>
      <template #actions="{ row }">
        <div class="table-actions">
          <LxButton
            v-perm="'system:package:update'"
            size="sm"
            variant="ghost"
            @click="openEdit(row)"
            >编辑
          </LxButton>
          <LxButton
            v-perm="'system:package:delete'"
            :aria-label="
              num(row.tenantCount) > 0
                ? `删除 ${row.packageName}（已绑定 ${num(row.tenantCount)} 个租户）`
                : undefined
            "
            :disabled="num(row.tenantCount) > 0"
            :title="num(row.tenantCount) > 0 ? '仍有租户绑定该产品包，请先解除绑定' : undefined"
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
      :title="editingId ? '编辑产品包' : '新建产品包'"
      description="选择企业可用的目录、菜单、按钮与接口，节点联动可级联勾选。"
      width="760px"
    >
      <form class="package-form" @submit.prevent="save">
        <div v-if="formError" class="form-error" role="alert">{{ formError }}</div>
        <div class="form-grid">
          <label class="form-field">
            <span>产品包编码</span>
            <LxInput
              v-model="form.packageCode"
              :disabled="!!editingId"
              aria-label="产品包编码"
              placeholder="如 basic_plan"
            />
          </label>
          <label class="form-field">
            <span>产品包名称</span>
            <LxInput
              v-model="form.packageName"
              aria-label="产品包名称"
              maxlength="128"
              placeholder="请输入产品包名称"
            />
          </label>
          <label class="form-field form-field--full">
            <span>备注</span>
            <LxInput
              v-model="form.remark"
              aria-label="产品包备注"
              maxlength="500"
              placeholder="请输入备注"
            />
          </label>
        </div>

        <section aria-label="产品包菜单列表" class="tree-panel">
          <header class="tree-toolbar">
            <div class="tree-toolbar__title">
              <span class="required-mark">*</span>
              <strong>菜单列表</strong>
              <span class="tree-toolbar__hint">展示企业可用的目录/菜单/按钮/接口</span>
            </div>
            <div class="tree-toolbar__actions">
              <LxButton size="sm" variant="ghost" @click="expandAll">展开全部</LxButton>
              <LxButton size="sm" variant="ghost" @click="collapseAll">收起全部</LxButton>
              <span aria-hidden="true" class="tree-toolbar__divider" />
              <label class="linkage-switch">
                <LxSwitch v-model="linked" label="节点联动" />
                <span>节点联动</span>
              </label>
              <LxButton size="sm" variant="secondary" @click="selectAll">全选</LxButton>
              <LxButton size="sm" variant="secondary" @click="invertSelection">反选</LxButton>
            </div>
          </header>
          <div v-if="treeLoading" class="tree-state">正在加载菜单…</div>
          <div v-else-if="treeError" class="tree-state tree-state--error">
            {{ treeError }}
            <LxButton size="sm" variant="secondary" @click="retryTree">重试</LxButton>
          </div>
          <div v-else-if="packageTree.length" class="tree-scroll">
            <PackageMenuTree
              :expanded-ids="expandedIds"
              :model-value="form.resourceIds"
              :nodes="packageTree"
              @toggle="onToggle"
              @toggle-expand="toggleExpand"
              @update:model-value="form.resourceIds = $event"
            />
          </div>
          <div v-else class="tree-state">暂无可选菜单</div>
          <footer class="tree-footer">
            <span>
              已选 {{ selectedStats.total }} 个资源 · 目录/菜单 {{ selectedStats.menu }} · 按钮
              {{ selectedStats.button }} · 接口 {{ selectedStats.api }}
            </span>
            <span class="tree-footer__hint">
              默认展开目录、折叠菜单；可逐级展开或使用“展开全部”
            </span>
          </footer>
        </section>
      </form>
      <template #footer>
        <LxButton variant="ghost" @click="dialogOpen = false">取消</LxButton>
        <LxButton
          :disabled="treeLoading || !!treeError"
          :loading="saving"
          variant="primary"
          @click="save"
        >
          {{ editingId ? '保存产品包' : '创建产品包' }}
        </LxButton>
      </template>
    </LxDialog>

    <LxDialog v-model:open="impactOpen" title="确认同步产品包变更" width="540px">
      <div v-if="pendingImpact" class="impact-panel">
        <p class="impact-lead">保存后将同步所有已绑定租户的套餐权限池与角色授权：</p>
        <dl class="impact-grid">
          <div>
            <dt>受影响租户</dt>
            <dd>{{ num(pendingImpact.affectedTenants) }} 个</dd>
          </div>
          <div>
            <dt>新增资源</dt>
            <dd>{{ pendingImpact.addedCount }} 个</dd>
          </div>
          <div>
            <dt>回收资源</dt>
            <dd>{{ pendingImpact.removedCount }} 个</dd>
          </div>
          <div>
            <dt>清理超权角色授权</dt>
            <dd>
              {{ num(pendingImpact.roleGrantsToRevoke) }} 行（{{ num(pendingImpact.rolesAffected) }}
              个角色）
            </dd>
          </div>
          <div>
            <dt>会话失效租户</dt>
            <dd>{{ num(pendingImpact.sessionInvalidatedTenants) }} 个</dd>
          </div>
          <div>
            <dt>变更后资源总数</dt>
            <dd>{{ pendingImpact.totalResourceCount }} 个</dd>
          </div>
        </dl>
        <p v-if="impactError" class="form-error" role="alert">{{ impactError }}</p>
      </div>
      <template #footer>
        <LxButton variant="ghost" @click="impactOpen = false">取消</LxButton>
        <LxButton :loading="impactSaving" variant="primary" @click="confirmImpactSave"
          >确认同步并保存
        </LxButton>
      </template>
    </LxDialog>
  </div>
</template>

<style lang="scss" scoped>
.package-page {
  display: grid;
  gap: var(--c-s4);
}

.resource-stats {
  color: var(--c-ink-600);
  font-size: var(--c-text-sm);
  white-space: nowrap;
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

.package-form {
  display: grid;
  gap: var(--c-s4);
}

.form-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: var(--c-s4);
}

.form-field {
  display: grid;
  gap: var(--c-s2);
  color: var(--c-ink-700);
  font-size: var(--c-text-sm);

  &--full {
    grid-column: 1 / -1;
  }
}

.form-error {
  padding: var(--c-s2) var(--c-s3);
  border: 1px solid var(--c-danger-border, var(--c-danger-fg));
  border-radius: var(--c-r-sm);
  background: var(--c-danger-bg);
  color: var(--c-danger-fg);
  font-size: var(--c-text-sm);
}

.tree-panel {
  display: grid;
  overflow: hidden;
  border: 1px solid var(--c-line);
  border-radius: var(--c-r-md);
  background: var(--c-paper);
}

.tree-toolbar {
  display: flex;
  padding: var(--c-s3) var(--c-s4);
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: var(--c-s3);
  border-bottom: 1px solid var(--c-line);
  background: var(--c-sunken);

  &__title {
    display: flex;
    align-items: baseline;
    gap: var(--c-s2);
    color: var(--c-ink-900);
    font-size: var(--c-text-sm);
  }

  &__hint {
    color: var(--c-ink-500);
    font-size: var(--c-text-sm);
    font-weight: 400;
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

.required-mark {
  color: var(--c-danger-fg);
}

.linkage-switch {
  display: inline-flex;
  align-items: center;
  gap: var(--c-s2);
  color: var(--c-ink-600);
  font-size: var(--c-text-sm);
  cursor: pointer;
}

.tree-scroll {
  max-height: 360px;
  padding: var(--c-s3);
  overflow-y: auto;
}

.tree-state {
  display: flex;
  min-height: 120px;
  padding: var(--c-s4);
  align-items: center;
  justify-content: center;
  gap: var(--c-s3);
  color: var(--c-ink-500);
  font-size: var(--c-text-sm);

  &--error {
    color: var(--c-danger-fg);
  }
}

.tree-footer {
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

.impact-panel {
  display: grid;
  gap: var(--c-s4);
}

.impact-lead {
  margin: 0;
  color: var(--c-ink-700);
  font-size: var(--c-text-md);
  line-height: 1.6;
}

.impact-grid {
  display: grid;
  margin: 0;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: var(--c-s3);

  div {
    padding: var(--c-s3);
    border: 1px solid var(--c-line);
    border-radius: var(--c-r-sm);
    background: var(--c-sunken);
  }

  dt {
    color: var(--c-ink-500);
    font-size: var(--c-text-sm);
  }

  dd {
    margin: var(--c-s1) 0 0;
    color: var(--c-ink-900);
    font-size: var(--c-text-lg);
    font-weight: 600;
    font-variant-numeric: tabular-nums;
  }
}

@media (max-width: 767px) {
  .form-grid,
  .impact-grid {
    grid-template-columns: minmax(0, 1fr);
  }
}
</style>
