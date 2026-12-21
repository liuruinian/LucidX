<script lang="ts" setup>
import { computed, ref } from 'vue';

import LxButton from '@/components/ui/LxButton.vue';
import LxInput from '@/components/ui/LxInput.vue';
import type { LedgerEntry, ReportColumn, ReportDefinition } from '@/types/extensions';

import { moveItem } from '../useExtensionAction';

defineOptions({ name: 'ReportDesigner' });

const emit = defineEmits<{ publish: [definition: ReportDefinition] }>();

const fields: Record<keyof LedgerEntry, string> = {
  reference: '单号',
  bookedOn: '入账日期',
  category: '分类',
  amount: '金额',
  email: '邮箱',
};
const keys = Object.keys(fields) as (keyof LedgerEntry)[];
const title = ref('');
const columns = ref<(ReportColumn & { include: boolean })[]>(
  keys.map((field) => ({ field, label: fields[field], include: field !== 'email' })),
);

const selected = computed(() =>
  columns.value
    .filter((column) => column.include)
    .map((column) => ({ field: column.field, label: column.label.trim() })),
);

function publish() {
  emit('publish', { title: title.value.trim(), columns: selected.value });
}
</script>

<template>
  <section class="panel">
    <h2>设计报表</h2>
    <div class="fields">
      <label>报表标题<LxInput v-model="title" maxlength="60" /></label>
    </div>
    <p>勾选需要的台账字段，修改列标题与顺序。单号为必选列。</p>
    <div v-for="(column, i) in columns" :key="column.field" class="column-editor">
      <label>
        <input
          v-model="column.include"
          :aria-label="`包含${fields[column.field]}`"
          :disabled="column.field === 'reference'"
          type="checkbox"
        />
        {{ fields[column.field] }}
      </label>
      <LxInput
        v-model="column.label"
        :aria-label="`第 ${i + 1} 列标题`"
        :disabled="!column.include"
        maxlength="18"
      />
      <LxButton
        :aria-label="`第 ${i + 1} 列上移`"
        :disabled="i === 0"
        size="sm"
        @click="moveItem(columns, i, -1)"
        >上移</LxButton
      >
      <LxButton
        :aria-label="`第 ${i + 1} 列下移`"
        :disabled="i === columns.length - 1"
        size="sm"
        @click="moveItem(columns, i, 1)"
        >下移</LxButton
      >
    </div>
    <div class="actions">
      <LxButton
        :disabled="!title.trim() || selected.some((column) => !column.label)"
        variant="primary"
        @click="publish"
        >保存报表</LxButton
      >
    </div>
  </section>
</template>

<style lang="scss" scoped>
.column-editor {
  display: grid;
  grid-template-columns: 6rem minmax(0, 1fr) auto auto;
  gap: var(--c-s2);
  align-items: center;
  font-size: var(--c-text-md);
}

@media (max-width: 480px) {
  .column-editor {
    grid-template-columns: 1fr 1fr;
  }
}
</style>
