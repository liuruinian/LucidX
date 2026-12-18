<script lang="ts" setup>
import {computed, onMounted, reactive, ref} from 'vue';
import {exportDictCsv, getDictPage, importDictCsv} from '@/api/dict';
import {LxDataTable, type LxColumn} from '@/components/data';
import LxPagination from '@/components/data/LxPagination.vue';
import LxButton from '@/components/ui/LxButton.vue';
import LxDialog from '@/components/ui/LxDialog.vue';
import LxIcon from '@/components/ui/LxIcon.vue';
import LxInput from '@/components/ui/LxInput.vue';
import LxInputNumber from '@/components/ui/LxInputNumber.vue';
import LxSelect from '@/components/ui/LxSelect.vue';
import LxStatusTag from '@/components/ui/LxStatusTag.vue';
import LxPageHeader from '@/components/patterns/LxPageHeader.vue';
import {useTable} from '@/composables/useTable';
import {toast} from '@/composables/useToast';
import {useDictStore} from '@/stores/dict';
import {useAuthStore} from '@/stores/auth';
import type {DictItem, DictImportResult, DictType} from '@/types/system';

defineOptions({name: 'DictView'});

const dictStore = useDictStore();
const authStore = useAuthStore();
const canImport = computed(
  () =>
    authStore.hasPermission('system:dict:create') && authStore.hasPermission('system:dict:update'),
);
const typeKeyword = ref('');
const typeStatus = ref('');
const selectedTypeCode = ref('');
const keyword = ref('');
const status = ref('');
const selectedIds = ref<string[]>([]);
const tableRef = ref<{ clearSelection?: () => void }>();

const table = useTable<DictItem>({
  filters: {typeCode: '', keyword: '', status: ''},
  fetchData: (query) =>
    getDictPage({
      ...query,
      typeCode: String(query.filters.typeCode ?? ''),
      keyword: String(query.filters.keyword ?? ''),
      status: String(query.filters.status ?? ''),
    }),
});

const visibleTypes = computed(() => {
  const query = typeKeyword.value.trim().toLowerCase();
  return dictStore.types.filter((type) => {
    const matchesKeyword =
      !query || `${type.typeCode} ${type.typeName}`.toLowerCase().includes(query);
    const matchesStatus = !typeStatus.value || type.status === typeStatus.value;
    return matchesKeyword && matchesStatus;
  });
});

const selectedType = computed(
  () => dictStore.types.find((type) => type.typeCode === selectedTypeCode.value) ?? null,
);

const columns: LxColumn<DictItem>[] = [
  {id: 'label', header: '标签', key: 'label', width: 'medium', slot: 'label'},
  {id: 'value', header: '值', key: 'value', width: 'medium', mono: true},
  {id: 'sortNo', header: '排序', key: 'sortNo', width: 'short', align: 'right'},
  {id: 'status', header: '状态', key: 'status', width: 'short', slot: 'status'},
  {id: 'remark', header: '备注', key: 'remark', width: 'medium'},
  {id: 'actions', header: '操作', width: 'medium', slot: 'actions'},
];

const typeDialogOpen = ref(false);
const editingTypeId = ref<string | null>(null);
const typeForm = reactive({
  typeCode: '',
  typeName: '',
  description: '',
  status: 'ACTIVE' as DictType['status'],
});
const typeSaving = ref(false);
const typeFormError = ref('');

const itemDialogOpen = ref(false);
const editingItemId = ref<string | null>(null);
const itemForm = reactive({
  typeCode: '',
  label: '',
  value: '',
  sortNo: 0,
  status: 'ACTIVE' as DictItem['status'],
  remark: '',
});
const itemSaving = ref(false);
const itemFormError = ref('');

const importOpen = ref(false);
const importFile = ref<File | null>(null);
const importUpsert = ref('false');
const importing = ref(false);
const importResult = ref<DictImportResult | null>(null);

const confirmOpen = ref(false);
const confirmTitle = ref('');
const confirmDescription = ref('');
const confirmAction = ref<(() => Promise<void>) | null>(null);
const confirming = ref(false);

function typeIcon(type: DictType) {
  if (type.typeCode.includes('tenant')) return 'building';
  if (type.typeCode.includes('scope') || type.typeCode.includes('role')) return 'shield';
  return 'book';
}

async function loadTypes(force = true) {
  try {
    await dictStore.loadTypes(force);
    if (!selectedTypeCode.value && dictStore.types[0]) {
      await selectType(dictStore.types[0].typeCode);
    }
  } catch (error) {
    toast(error instanceof Error ? error.message : '字典类型加载失败', {type: 'error'});
  }
}

async function selectType(typeCode: string) {
  selectedTypeCode.value = typeCode;
  keyword.value = '';
  status.value = '';
  selectedIds.value = [];
  tableRef.value?.clearSelection?.();
  await reloadItems();
}

async function reloadItems() {
  if (!selectedTypeCode.value) return;
  try {
    await table.applyFilters({
      typeCode: selectedTypeCode.value,
      keyword: keyword.value,
      status: status.value,
    });
  } catch (error) {
    toast(error instanceof Error ? error.message : '字典项加载失败', {type: 'error'});
  }
}

function openTypeCreate() {
  editingTypeId.value = null;
  Object.assign(typeForm, {typeCode: '', typeName: '', description: '', status: 'ACTIVE'});
  typeFormError.value = '';
  typeDialogOpen.value = true;
}

function openTypeEdit(type: DictType) {
  editingTypeId.value = type.id;
  Object.assign(typeForm, {
    typeCode: type.typeCode,
    typeName: type.typeName,
    description: type.description ?? '',
    status: type.status,
  });
  typeFormError.value = '';
  typeDialogOpen.value = true;
}

async function saveType() {
  typeFormError.value = '';
  if (!typeForm.typeCode.trim() || !typeForm.typeName.trim()) {
    typeFormError.value = '请填写字典类型编码和名称';
    return;
  }
  typeSaving.value = true;
  try {
    if (editingTypeId.value) {
      await dictStore.updateType({
        id: editingTypeId.value,
        typeName: typeForm.typeName,
        description: typeForm.description,
        status: typeForm.status,
      });
      toast('字典类型已更新', {type: 'success'});
    } else {
      await dictStore.createType({
        typeCode: typeForm.typeCode,
        typeName: typeForm.typeName,
        description: typeForm.description,
      });
      selectedTypeCode.value = typeForm.typeCode;
      toast('字典类型已创建', {type: 'success'});
    }
    typeDialogOpen.value = false;
    await loadTypes(true);
    if (selectedTypeCode.value) await reloadItems();
  } catch (error) {
    typeFormError.value = error instanceof Error ? error.message : '保存失败，请稍后重试';
  } finally {
    typeSaving.value = false;
  }
}

function openItemCreate() {
  if (!selectedType.value) return;
  editingItemId.value = null;
  Object.assign(itemForm, {
    typeCode: selectedType.value.typeCode,
    label: '',
    value: '',
    sortNo: 0,
    status: 'ACTIVE',
    remark: '',
  });
  itemFormError.value = '';
  itemDialogOpen.value = true;
}

function openItemEdit(row: DictItem) {
  editingItemId.value = row.id;
  Object.assign(itemForm, {
    typeCode: row.typeCode,
    label: row.label,
    value: row.value,
    sortNo: row.sortNo,
    status: row.status,
    remark: row.remark ?? '',
  });
  itemFormError.value = '';
  itemDialogOpen.value = true;
}

async function saveItem() {
  itemFormError.value = '';
  if (!itemForm.label.trim() || !itemForm.value.trim()) {
    itemFormError.value = '请填写标签和值';
    return;
  }
  itemSaving.value = true;
  try {
    if (editingItemId.value) {
      await dictStore.updateItem(
        {
          id: editingItemId.value,
          label: itemForm.label,
          value: itemForm.value,
          sortNo: itemForm.sortNo,
          status: itemForm.status,
          remark: itemForm.remark,
        },
        itemForm.typeCode,
      );
      toast('字典项已更新', {type: 'success'});
    } else {
      await dictStore.createItem({
        typeCode: itemForm.typeCode,
        label: itemForm.label,
        value: itemForm.value,
        sortNo: itemForm.sortNo,
        remark: itemForm.remark,
      });
      toast('字典项已创建', {type: 'success'});
    }
    itemDialogOpen.value = false;
    await dictStore.loadTypes(true);
    await reloadItems();
  } catch (error) {
    itemFormError.value = error instanceof Error ? error.message : '保存失败，请稍后重试';
  } finally {
    itemSaving.value = false;
  }
}

function askConfirm(title: string, description: string, action: () => Promise<void>) {
  confirmTitle.value = title;
  confirmDescription.value = description;
  confirmAction.value = action;
  confirmOpen.value = true;
}

function removeType(type: DictType) {
  askConfirm('删除字典类型', `确认删除「${type.typeName}」？删除后不可恢复。`, async () => {
    await dictStore.removeType(type.id);
    if (selectedTypeCode.value === type.typeCode) selectedTypeCode.value = '';
    toast('字典类型已删除', {type: 'success'});
    await loadTypes(true);
  });
}

function removeItem(row: DictItem) {
  askConfirm('删除字典项', `确认删除「${row.label}」？删除后不可恢复。`, async () => {
    await dictStore.removeItem(row.id, row.typeCode);
    selectedIds.value = [];
    tableRef.value?.clearSelection?.();
    toast('字典项已删除', {type: 'success'});
    await dictStore.loadTypes(true);
    await reloadItems();
  });
}

async function batchChangeStatus(nextStatus: DictItem['status']) {
  if (!selectedIds.value.length || !selectedTypeCode.value) return;
  try {
    const count = selectedIds.value.length;
    await dictStore.changeStatus(selectedIds.value, nextStatus, selectedTypeCode.value);
    selectedIds.value = [];
    tableRef.value?.clearSelection?.();
    toast(`已${nextStatus === 'ACTIVE' ? '启用' : '停用'} ${count} 项`, {type: 'success'});
    await dictStore.loadTypes(true);
    await reloadItems();
  } catch (error) {
    toast(error instanceof Error ? error.message : '批量操作失败', {type: 'error'});
  }
}

function batchDelete() {
  if (!selectedIds.value.length || !selectedTypeCode.value) return;
  const count = selectedIds.value.length;
  askConfirm('批量删除字典项', `确认删除选中的 ${count} 个字典项？删除后不可恢复。`, async () => {
    await dictStore.batchRemove(selectedIds.value, selectedTypeCode.value);
    selectedIds.value = [];
    tableRef.value?.clearSelection?.();
    toast(`已删除 ${count} 个字典项`, {type: 'success'});
    await dictStore.loadTypes(true);
    await reloadItems();
  });
}

async function runConfirm() {
  if (!confirmAction.value) return;
  confirming.value = true;
  try {
    await confirmAction.value();
    confirmOpen.value = false;
  } catch (error) {
    toast(error instanceof Error ? error.message : '操作失败', {type: 'error'});
  } finally {
    confirming.value = false;
  }
}

function downloadBlob(blob: Blob, filename: string) {
  const url = URL.createObjectURL(blob);
  const anchor = document.createElement('a');
  anchor.href = url;
  anchor.download = filename;
  anchor.click();
  URL.revokeObjectURL(url);
}

async function exportCsv() {
  try {
    const blob = await exportDictCsv({
      typeCode: selectedTypeCode.value || undefined,
      keyword: keyword.value || undefined,
      status: status.value || undefined,
    });
    downloadBlob(blob, `dict-${selectedTypeCode.value || 'all'}-${Date.now()}.csv`);
    toast('字典已导出', {type: 'success'});
  } catch (error) {
    toast(error instanceof Error ? error.message : '导出失败', {type: 'error'});
  }
}

function openImport() {
  importFile.value = null;
  importUpsert.value = 'false';
  importResult.value = null;
  importOpen.value = true;
}

async function submitImport() {
  if (!importFile.value) return;
  importing.value = true;
  importResult.value = null;
  try {
    const result = await importDictCsv(importFile.value, importUpsert.value === 'true');
    importResult.value = result;
    if (result.failureCount === 0) {
      toast(`导入完成：新增 ${result.successCount}，更新 ${result.updateCount}`, {
        type: 'success',
      });
      dictStore.invalidate();
      await dictStore.loadTypes(true);
      await reloadItems();
    }
  } catch (error) {
    toast(error instanceof Error ? error.message : '导入失败', {type: 'error'});
  } finally {
    importing.value = false;
  }
}

onMounted(() => loadTypes(true));
</script>

<template>
  <div class="dict-page">
    <LxPageHeader subtitle="维护全局字典类型与字典项，为业务页面提供统一枚举。" title="字典管理">
      <template #actions>
        <LxButton v-if="canImport" variant="secondary" @click="openImport">导入 CSV</LxButton>
        <LxButton v-perm="'system:dict:create'" variant="secondary" @click="openTypeCreate"
        >新建类型
        </LxButton
        >
        <LxButton
          v-perm="'system:dict:create'"
          :disabled="!selectedType"
          variant="primary"
          @click="openItemCreate"
        >
          新建字典项
        </LxButton>
      </template>
    </LxPageHeader>

    <div class="dict-workspace">
      <aside class="dict-sidebar">
        <div class="dict-sidebar__header">
          <div>
            <h2>字典类型</h2>
            <p>{{ dictStore.types.length }} 个类型</p>
          </div>
          <LxButton
            v-perm="'system:dict:create'"
            aria-label="新建字典类型"
            icon-only
            size="sm"
            variant="ghost"
            @click="openTypeCreate"
          >
            <LxIcon :size="16" name="plus"/>
          </LxButton>
        </div>
        <div class="dict-sidebar__filters">
          <LxInput
            v-model="typeKeyword"
            aria-label="搜索字典类型"
            clearable
            placeholder="搜索类型编码或名称"
          />
          <LxSelect
            v-model="typeStatus"
            :options="[
              { value: '', label: '全部状态' },
              { value: 'ACTIVE', label: '启用' },
              { value: 'DISABLED', label: '停用' },
            ]"
            label="类型状态"
          />
        </div>
        <div class="dict-type-list">
          <button
            v-for="type in visibleTypes"
            :key="type.id"
            :class="{ 'is-active': type.typeCode === selectedTypeCode }"
            class="dict-type"
            type="button"
            @click="selectType(type.typeCode)"
          >
            <span class="dict-type__icon"><LxIcon :name="typeIcon(type)" :size="17"/></span>
            <span class="dict-type__text">
              <strong>{{ type.typeName }}</strong>
              <small>{{ type.typeCode }}</small>
            </span>
            <span class="dict-type__count">{{ type.itemCount }}</span>
          </button>
          <div v-if="!visibleTypes.length" class="dict-sidebar__empty">没有匹配的字典类型</div>
        </div>
        <p class="dict-sidebar__scroll-hint">左右滑动查看更多类型</p>
      </aside>

      <section class="dict-main">
        <template v-if="selectedType">
          <header class="dict-main__header">
            <div>
              <div class="dict-main__title">
                <h2>{{ selectedType.typeName }}</h2>
                <LxStatusTag :status="selectedType.status"/>
                <span v-if="selectedType.systemFlag" class="system-badge">系统内置</span>
              </div>
              <p>{{ selectedType.description || '暂无类型说明' }}</p>
              <code>{{ selectedType.typeCode }}</code>
            </div>
            <div class="dict-main__header-actions">
              <LxButton
                v-perm="'system:dict:update'"
                size="sm"
                variant="ghost"
                @click="openTypeEdit(selectedType)"
              >编辑类型
              </LxButton
              >
              <LxButton
                v-if="!selectedType.systemFlag"
                v-perm="'system:dict:delete'"
                size="sm"
                variant="danger"
                @click="removeType(selectedType)"
              >删除类型
              </LxButton
              >
            </div>
          </header>

          <div class="dict-toolbar">
            <LxInput
              v-model="keyword"
              aria-label="搜索字典项"
              clearable
              placeholder="搜索标签或值"
              @keyup.enter="reloadItems"
            />
            <LxSelect
              v-model="status"
              :disabled="table.loading.value"
              :options="[
                { value: '', label: '全部状态' },
                { value: 'ACTIVE', label: '启用' },
                { value: 'DISABLED', label: '停用' },
              ]"
              label="字典项状态"
            />
            <LxButton :loading="table.loading.value" variant="secondary" @click="reloadItems"
            >查询
            </LxButton
            >
            <LxButton
              :disabled="table.loading.value"
              variant="ghost"
              @click="
                keyword = '';
                status = '';
                reloadItems();
              "
            >重置
            </LxButton
            >
            <span class="dict-toolbar__count">共 {{ table.total.value }} 项</span>
          </div>

          <div v-if="selectedIds.length" class="dict-batchbar">
            <span>已选择 {{ selectedIds.length }} 项</span>
            <LxButton
              v-perm="'system:dict:update'"
              size="sm"
              variant="secondary"
              @click="batchChangeStatus('ACTIVE')"
            >批量启用
            </LxButton
            >
            <LxButton
              v-perm="'system:dict:update'"
              size="sm"
              variant="secondary"
              @click="batchChangeStatus('DISABLED')"
            >批量停用
            </LxButton
            >
            <LxButton v-perm="'system:dict:delete'" size="sm" variant="danger" @click="batchDelete"
            >批量删除
            </LxButton
            >
            <LxButton v-perm="'system:dict:list'" size="sm" variant="ghost" @click="exportCsv"
            >导出所选范围
            </LxButton
            >
          </div>

          <div v-if="table.error.value" class="dict-error">
            <span>字典项加载失败，请重试。</span>
            <LxButton size="sm" variant="secondary" @click="reloadItems">重新加载</LxButton>
          </div>

          <LxDataTable
            ref="tableRef"
            :columns="columns"
            :empty-text="
              selectedType.itemCount
                ? '没有匹配的字典项，请调整筛选条件'
                : '该类型暂无字典项，点击右上角新建'
            "
            :loading="table.loading.value"
            :row-key="(row: DictItem) => row.id"
            :rows="table.rows.value"
            density="compact"
            label="字典项列表"
            selectable
            @selection-change="selectedIds = $event"
            @sort-change="table.changeSort"
          >
            <template #label="{ row }">
              <span class="dict-label">
                <LxIcon v-if="row.systemFlag" :size="14" name="key"/>
                <strong>{{ row.label }}</strong>
              </span>
            </template>
            <template #status="{ row }">
              <LxStatusTag :status="row.status"/>
            </template>
            <template #actions="{ row }">
              <div class="table-actions">
                <LxButton
                  v-perm="'system:dict:update'"
                  size="sm"
                  variant="ghost"
                  @click="openItemEdit(row)"
                >编辑
                </LxButton
                >
                <LxButton
                  v-if="!row.systemFlag"
                  v-perm="'system:dict:delete'"
                  size="sm"
                  variant="danger"
                  @click="removeItem(row)"
                >删除
                </LxButton
                >
              </div>
            </template>
          </LxDataTable>
          <LxPagination
            v-model:page="table.pageNum.value"
            v-model:size="table.pageSize.value"
            :total="table.total.value"
            @change="table.load"
          />
        </template>
        <div v-else class="dict-main__empty">
          <LxIcon :size="28" name="book"/>
          <h3>还没有字典类型</h3>
          <p>先创建一个字典类型，再添加字典项。</p>
          <LxButton v-perm="'system:dict:create'" variant="primary" @click="openTypeCreate"
          >新建字典类型
          </LxButton
          >
        </div>
      </section>
    </div>

    <LxDialog
      v-model:open="typeDialogOpen"
      :title="editingTypeId ? '编辑字典类型' : '新建字典类型'"
      placement="right"
      width="520px"
    >
      <form class="form-grid" @submit.prevent="saveType">
        <label
        >类型编码
          <LxInput
            v-model="typeForm.typeCode"
            :disabled="!!editingTypeId"
            placeholder="如 order_status"
          />
        </label>
        <label>类型名称
          <LxInput v-model="typeForm.typeName" placeholder="如 订单状态"/>
        </label>
        <label class="form-grid__full"
        >说明
          <LxInput v-model="typeForm.description" placeholder="可选"
          />
        </label>
        <label v-if="editingTypeId">
          状态
          <LxSelect
            v-model="typeForm.status"
            :options="[
              { value: 'ACTIVE', label: '启用' },
              { value: 'DISABLED', label: '停用' },
            ]"
            label="类型状态"
          />
        </label>
        <p v-if="typeFormError" class="form-error form-grid__full" role="alert">
          {{ typeFormError }}
        </p>
      </form>
      <template #footer>
        <LxButton variant="ghost" @click="typeDialogOpen = false">取消</LxButton>
        <LxButton :loading="typeSaving" variant="primary" @click="saveType">保存</LxButton>
      </template>
    </LxDialog>

    <LxDialog
      v-model:open="itemDialogOpen"
      :title="editingItemId ? '编辑字典项' : '新建字典项'"
      placement="right"
      width="560px"
    >
      <form class="form-grid" @submit.prevent="saveItem">
        <label class="form-grid__full">
          字典类型
          <LxInput v-model="itemForm.typeCode" disabled/>
        </label>
        <label>标签
          <LxInput v-model="itemForm.label" placeholder="如 待支付"/>
        </label>
        <label
        >值
          <LxInput
            v-model="itemForm.value"
            :disabled="!!editingItemId && selectedType?.systemFlag"
            placeholder="如 PENDING"
          />
        </label>
        <label>排序
          <LxInputNumber v-model="itemForm.sortNo" :min="0"/>
        </label>
        <label>
          状态
          <LxSelect
            v-model="itemForm.status"
            :options="[
              { value: 'ACTIVE', label: '启用' },
              { value: 'DISABLED', label: '停用' },
            ]"
            label="字典项状态"
          />
        </label>
        <label class="form-grid__full"
        >备注
          <LxInput v-model="itemForm.remark" placeholder="可选"
          />
        </label>
        <p v-if="selectedType?.systemFlag" class="form-hint form-grid__full">
          系统内置字典项不允许修改值或删除。
        </p>
        <p v-if="itemFormError" class="form-error form-grid__full" role="alert">
          {{ itemFormError }}
        </p>
      </form>
      <template #footer>
        <LxButton variant="ghost" @click="itemDialogOpen = false">取消</LxButton>
        <LxButton :loading="itemSaving" variant="primary" @click="saveItem">保存</LxButton>
      </template>
    </LxDialog>

    <LxDialog v-model:open="importOpen" title="导入字典 CSV" width="640px">
      <div class="import-panel">
        <p class="import-panel__hint">
          文件列：typeCode、label、value、sortNo、status、remark。单次最多 1000 行。
        </p>
        <label class="file-field">
          <span>CSV 文件</span>
          <input
            accept=".csv,text/csv"
            type="file"
            @change="importFile = ($event.target as HTMLInputElement).files?.[0] ?? null"
          />
        </label>
        <label class="import-panel__mode">
          <span>导入模式</span>
          <LxSelect
            v-model="importUpsert"
            :options="[
              { value: 'false', label: '仅新增' },
              { value: 'true', label: '新增 + 更新' },
            ]"
            label="导入模式"
          />
        </label>
        <div
          v-if="importResult"
          :class="{ 'has-error': importResult.failureCount > 0 }"
          class="import-result"
        >
          <strong>导入结果</strong>
          <p>
            总计 {{ importResult.totalRows }} 行，新增 {{ importResult.successCount }}，更新
            {{ importResult.updateCount }}，失败 {{ importResult.failureCount }}。
          </p>
          <ul v-if="importResult.errors.length">
            <li v-for="error in importResult.errors" :key="`${error.rowNumber}-${error.message}`">
              第 {{ error.rowNumber }} 行：{{ error.message }}
            </li>
          </ul>
        </div>
      </div>
      <template #footer>
        <LxButton variant="ghost" @click="importOpen = false">关闭</LxButton>
        <LxButton
          :disabled="!importFile"
          :loading="importing"
          variant="primary"
          @click="submitImport"
        >开始导入
        </LxButton
        >
      </template>
    </LxDialog>

    <LxDialog v-model:open="confirmOpen" :title="confirmTitle" width="440px">
      <p class="confirm-text">{{ confirmDescription }}</p>
      <template #footer>
        <LxButton variant="ghost" @click="confirmOpen = false">取消</LxButton>
        <LxButton :loading="confirming" variant="danger" @click="runConfirm">确认</LxButton>
      </template>
    </LxDialog>
  </div>
</template>

<style lang="scss" scoped>
.dict-page {
  display: grid;
  gap: var(--c-s5);
}

.dict-workspace {
  display: grid;
  min-height: 620px;
  grid-template-columns: 264px minmax(0, 1fr);
  overflow: hidden;
  border: 1px solid var(--c-line);
  border-radius: var(--c-r-md);
  background: var(--c-paper);
}

.dict-sidebar {
  display: flex;
  min-width: 0;
  padding: var(--c-s4);
  flex-direction: column;
  gap: var(--c-s4);
  border-right: 1px solid var(--c-line);
  background: var(--c-sunken);

  &__header {
    display: flex;
    align-items: flex-start;
    justify-content: space-between;
    gap: var(--c-s3);

    h2 {
      margin: 0;
      color: var(--c-ink-900);
      font-size: var(--c-text-xl);
      font-weight: 600;
    }

    p {
      margin: 4px 0 0;
      color: var(--c-ink-500);
      font-size: var(--c-text-sm);
    }
  }

  &__filters {
    display: grid;
    gap: var(--c-s2);
  }

  &__empty {
    padding: var(--c-s6) var(--c-s3);
    color: var(--c-ink-500);
    font-size: var(--c-text-md);
    text-align: center;
  }

  &__scroll-hint {
    display: none;
    margin: 0;
    color: var(--c-ink-500);
    font-size: var(--c-text-sm);
    text-align: center;
  }
}

.dict-type-list {
  display: grid;
  min-height: 0;
  overflow-y: auto;
  gap: var(--c-s1);
}

.dict-type {
  display: flex;
  width: 100%;
  min-height: 52px;
  padding: var(--c-s2) var(--c-s3);
  align-items: center;
  gap: var(--c-s3);
  border: 1px solid transparent;
  border-radius: var(--c-r-sm);
  background: transparent;
  color: var(--c-ink-700);
  text-align: left;
  cursor: pointer;

  &:hover {
    background: var(--c-hover);
  }

  &.is-active {
    border-color: var(--c-line-strong);
    background: var(--c-paper);
    color: var(--c-ink-900);
    box-shadow: var(--c-e1);
  }

  &__icon {
    display: grid;
    width: 30px;
    height: 30px;
    flex: 0 0 30px;
    place-items: center;
    border-radius: var(--c-r-sm);
    background: var(--c-sidebar-active);
    color: var(--c-brand-700);
  }

  &__text {
    display: grid;
    min-width: 0;
    flex: 1;
    gap: 3px;

    strong {
      overflow: hidden;
      font-size: var(--c-text-lg);
      font-weight: 500;
      text-overflow: ellipsis;
      white-space: nowrap;
    }

    small {
      overflow: hidden;
      color: var(--c-ink-500);
      font-family: var(--c-font-mono);
      font-size: var(--c-text-sm);
      text-overflow: ellipsis;
      white-space: nowrap;
    }
  }

  &__count {
    min-width: 24px;
    color: var(--c-ink-500);
    font-size: var(--c-text-sm);
    font-variant-numeric: tabular-nums;
    text-align: right;
  }
}

.dict-main {
  min-width: 0;
  padding: var(--c-s5);

  &__header {
    display: flex;
    padding-bottom: var(--c-s4);
    align-items: flex-start;
    justify-content: space-between;
    gap: var(--c-s4);
    border-bottom: 1px solid var(--c-line);
  }

  &__title {
    display: flex;
    flex-wrap: wrap;
    align-items: center;
    gap: var(--c-s2);

    h2 {
      margin: 0;
      color: var(--c-ink-900);
      font-size: var(--c-text-2xl);
      font-weight: 600;
      letter-spacing: -0.025em;
    }
  }

  &__header p {
    margin: 6px 0;
    color: var(--c-ink-600);
    font-size: var(--c-text-md);
  }

  &__header code {
    color: var(--c-ink-500);
    font-family: var(--c-font-mono);
    font-size: var(--c-text-sm);
  }

  &__header-actions {
    display: flex;
    flex-shrink: 0;
    gap: var(--c-s1);
  }

  &__empty {
    display: grid;
    min-height: 520px;
    place-items: center;
    align-content: center;
    gap: var(--c-s3);
    color: var(--c-ink-500);
    text-align: center;

    h3 {
      margin: 0;
      color: var(--c-ink-900);
      font-size: var(--c-text-xl);
    }

    p {
      margin: 0;
    }
  }
}

.system-badge {
  display: inline-flex;
  height: 22px;
  padding: 0 7px;
  align-items: center;
  border-radius: 4px;
  background: var(--c-brand-50);
  color: var(--c-brand-700);
  font-size: var(--c-text-sm);
  font-weight: 500;
}

.dict-toolbar {
  display: flex;
  padding: var(--c-s3) var(--c-s4);
  flex-wrap: wrap;
  align-items: center;
  gap: var(--c-s2);
  border: 1px solid var(--c-line);
  border-radius: var(--c-r-md);
  background: var(--c-sunken);

  :deep(.lx-input) {
    width: min(320px, 100%);
  }

  :deep(.lx-select-trigger) {
    width: 140px;
  }

  &__count {
    margin-left: auto;
    color: var(--c-ink-500);
    font-size: var(--c-text-sm);
    font-variant-numeric: tabular-nums;
  }
}

.dict-batchbar {
  display: flex;
  margin-bottom: var(--c-s3);
  padding: var(--c-s2) var(--c-s3);
  flex-wrap: wrap;
  align-items: center;
  gap: var(--c-s2);
  border: 1px solid var(--c-line);
  border-radius: var(--c-r-sm);
  background: var(--c-sunken);
  color: var(--c-ink-700);
  font-size: var(--c-text-md);
}

.dict-error {
  display: flex;
  margin-bottom: var(--c-s3);
  padding: var(--c-s3);
  align-items: center;
  justify-content: space-between;
  gap: var(--c-s3);
  border-radius: var(--c-r-sm);
  background: var(--c-danger-bg);
  color: var(--c-danger-fg);
  font-size: var(--c-text-md);
}

.dict-label {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  color: var(--c-ink-900);

  svg {
    color: var(--c-brand-700);
  }
}

.table-actions {
  display: flex;
  gap: 2px;
}

.form-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: var(--c-s4);

  label {
    display: grid;
    gap: var(--c-s2);
    color: var(--c-ink-700);
    font-size: var(--c-text-md);
    font-weight: 500;
  }

  &__full {
    grid-column: 1 / -1;
  }
}

.form-error,
.form-hint {
  margin: 0;
  font-size: var(--c-text-md);
}

.form-error {
  color: var(--c-danger-fg);
}

.form-hint {
  color: var(--c-warning-fg);
}

.confirm-text {
  margin: 0;
  color: var(--c-ink-700);
  font-size: var(--c-text-lg);
  line-height: 1.6;
}

.import-panel {
  display: grid;
  gap: var(--c-s4);

  &__hint {
    margin: 0;
    padding: var(--c-s3);
    border-radius: var(--c-r-sm);
    background: var(--c-info-bg);
    color: var(--c-info-fg);
    font-size: var(--c-text-md);
    line-height: 1.6;
  }

  &__mode,
  .file-field {
    display: grid;
    gap: var(--c-s2);
    color: var(--c-ink-700);
    font-size: var(--c-text-md);
    font-weight: 500;
  }
}

.import-result {
  padding: var(--c-s4);
  border: 1px solid var(--c-line);
  border-radius: var(--c-r-sm);
  background: var(--c-sunken);

  &.has-error {
    border-color: color-mix(in srgb, var(--c-danger-fg) 30%, var(--c-line));
    background: var(--c-danger-bg);
    color: var(--c-danger-fg);
  }

  p {
    margin: var(--c-s2) 0 0;
  }

  ul {
    max-height: 180px;
    margin: var(--c-s2) 0 0;
    padding-left: var(--c-s5);
    overflow-y: auto;
    font-size: var(--c-text-md);
  }
}

@media (max-width: 1100px) {
  .dict-workspace {
    grid-template-columns: 220px minmax(0, 1fr);
  }
}

@media (max-width: 900px) {
  .dict-workspace {
    grid-template-columns: 1fr;
  }

  .dict-sidebar {
    border-right: 0;
    border-bottom: 1px solid var(--c-line);
  }

  .dict-type-list {
    display: flex;
    padding-bottom: var(--c-s1);
    overflow-x: auto;
  }

  .dict-type {
    min-width: 210px;
  }

  .dict-sidebar__scroll-hint {
    display: block;
  }
}

@media (max-width: 640px) {
  .dict-main {
    padding: var(--c-s4) var(--c-s3);

    &__header {
      flex-direction: column;
    }
  }

  .form-grid {
    grid-template-columns: 1fr;
  }

  .dict-toolbar__count {
    width: 100%;
    margin-left: 0;
  }

  .dict-toolbar {
    align-items: stretch;

    :deep(.lx-input),
    :deep(.lx-select-trigger) {
      width: 100%;
    }

    :deep(.lx-button) {
      flex: 1;
    }
  }
}
</style>
