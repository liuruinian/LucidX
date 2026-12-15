<script setup lang="ts">
import { computed, reactive, ref } from 'vue';
import LxButton from '@/components/ui/LxButton.vue';
import LxDialog from '@/components/ui/LxDialog.vue';
import LxInput from '@/components/ui/LxInput.vue';
import LxInputNumber from '@/components/ui/LxInputNumber.vue';
import LxSelect from '@/components/ui/LxSelect.vue';
import { LxDataTable, type LxColumn } from '@/components/data';
import LxFilterBar from '@/components/data/LxFilterBar.vue';
import LxPageHeader from '@/components/patterns/LxPageHeader.vue';
import { useDictStore } from '@/stores/dict';
import type { DictEntry } from '@/types/system';

defineOptions({ name: 'DictView' });

const dictStore = useDictStore();
const keyword = ref('');
const status = ref('');
const dialogOpen = ref(false);
const editingId = ref<string | null>(null);

function emptyForm(): Omit<DictEntry, 'id'> {
  return {
    type: '',
    label: '',
    value: '',
    sortNo: 0,
    status: 'ACTIVE',
    remark: '',
  };
}

const form = reactive<Omit<DictEntry, 'id'>>(emptyForm());
const filteredEntries = computed(() => {
  const normalized = keyword.value.trim().toLowerCase();
  return dictStore.entries.filter((entry) => {
    const matchesKeyword =
      !normalized ||
      `${entry.type} ${entry.label} ${entry.value}`.toLowerCase().includes(normalized);
    const matchesStatus = !status.value || entry.status === status.value;
    return matchesKeyword && matchesStatus;
  });
});

const columns: LxColumn<DictEntry>[] = [
  { id: 'type', header: '字典类型', key: 'type', width: 'medium' },
  { id: 'label', header: '标签', key: 'label', width: 'medium' },
  { id: 'value', header: '值', key: 'value', width: 'medium', mono: true },
  { id: 'sortNo', header: '排序', key: 'sortNo', width: 'short', align: 'right' },
  { id: 'status', header: '状态', key: 'status', width: 'short' },
  { id: 'remark', header: '备注', key: 'remark', width: 'long' },
  { id: 'actions', header: '操作', width: 'medium', slot: 'actions' },
];

function openCreate() {
  editingId.value = null;
  Object.assign(form, emptyForm());
  dialogOpen.value = true;
}

function openEdit(row: DictEntry) {
  editingId.value = row.id;
  Object.assign(form, {
    type: row.type,
    label: row.label,
    value: row.value,
    sortNo: row.sortNo,
    status: row.status,
    remark: row.remark ?? '',
  });
  dialogOpen.value = true;
}

function save() {
  if (editingId.value) {
    dictStore.update({ ...form, id: editingId.value });
  } else {
    dictStore.create({ ...form });
  }
  dialogOpen.value = false;
}

function remove(row: DictEntry) {
  if (!window.confirm(`确认删除字典项「${row.label}」？`)) return;
  dictStore.remove(row.id);
}
</script>

<template>
  <div class="dict-page">
    <LxPageHeader title="字典管理" subtitle="字典类型与字典项维护。">
      <template #actions>
        <LxButton variant="primary" @click="openCreate">新建字典项</LxButton>
      </template>
    </LxPageHeader>

    <p class="demo-notice">
      当前后端尚未实现字典域，本页为 localStorage 本地 CRUD 演示；接入真实接口后替换 store 即可。
    </p>

    <LxFilterBar
      @reset="
        keyword = '';
        status = '';
      "
    >
      <LxInput v-model="keyword" placeholder="类型、标签或值" aria-label="字典关键字" />
      <LxSelect
        v-model="status"
        label="字典状态"
        :options="[
          { value: '', label: '全部' },
          { value: 'ACTIVE', label: '启用' },
          { value: 'DISABLED', label: '停用' },
        ]"
      />
    </LxFilterBar>

    <LxDataTable
      :rows="filteredEntries"
      :columns="columns"
      :row-key="(row: DictEntry) => row.id"
      label="字典列表"
    >
      <template #actions="{ row }">
        <div class="table-actions">
          <LxButton size="sm" variant="ghost" @click="openEdit(row)">编辑</LxButton>
          <LxButton size="sm" variant="danger" @click="remove(row)">删除</LxButton>
        </div>
      </template>
    </LxDataTable>

    <LxDialog
      v-model:open="dialogOpen"
      :title="editingId ? '编辑字典项' : '新建字典项'"
      width="560px"
    >
      <form class="form-grid" @submit.prevent="save">
        <label>字典类型<LxInput v-model="form.type" /></label>
        <label>标签<LxInput v-model="form.label" /></label>
        <label>值<LxInput v-model="form.value" /></label>
        <label>排序<LxInputNumber v-model="form.sortNo" /></label>
        <label
          >状态<LxSelect
            v-model="form.status"
            label="字典状态"
            :options="[
              { value: 'ACTIVE', label: '启用' },
              { value: 'DISABLED', label: '停用' },
            ]"
        /></label>
        <label>备注<LxInput v-model="form.remark" /></label>
      </form>
      <template #footer>
        <LxButton variant="ghost" @click="dialogOpen = false">取消</LxButton>
        <LxButton variant="primary" @click="save">保存</LxButton>
      </template>
    </LxDialog>
  </div>
</template>

<style scoped lang="scss">
.dict-page {
  display: grid;
  gap: var(--c-s4);
}

.demo-notice {
  margin: 0;
  padding: var(--c-s3) var(--c-s4);
  border: 1px solid color-mix(in srgb, var(--c-warning-fg) 25%, var(--c-line));
  border-radius: var(--c-r-md);
  background: var(--c-warning-bg);
  color: var(--c-warning-fg);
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

@media (max-width: 767px) {
  .form-grid {
    grid-template-columns: minmax(0, 1fr);
  }
}
</style>
