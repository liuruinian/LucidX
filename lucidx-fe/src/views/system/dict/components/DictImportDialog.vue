<script lang="ts" setup>
import { computed, ref, watch } from 'vue';
import { importDictCsv } from '@/api/dict';
import LxButton from '@/components/ui/LxButton.vue';
import LxDialog from '@/components/ui/LxDialog.vue';
import LxSelect from '@/components/ui/LxSelect.vue';
import { useDictStore } from '@/stores/dict';
import type { DictImportResult, DictType } from '@/types/system';
import { download, errorMessage } from '../dictionary';

const props = defineProps<{ type: DictType }>();
const emit = defineEmits<{ close: []; imported: [] }>();
const store = useDictStore();
const scope = ref('current');
const mode = ref('create');
const selected = ref<File>();
const picker = ref<HTMLInputElement>();
const busy = ref(false);
const accepted = ref(false);
const result = ref<DictImportResult>();
const error = ref('');
const confirmed = computed(() => mode.value === 'upsert' || scope.value === 'multiple');
const finished = computed(() => result.value?.failureCount === 0);
const fileError = computed(() => {
  const file = selected.value;
  if (!file) return '';
  if (!/\.csv$/i.test(file.name)) return '请选择 .csv 格式的文件。';
  if (!file.size) return '文件内容为空，请选择包含字典项的文件。';
  if (file.size > 1024 * 1024) return '文件不能超过 1 MiB，请拆分后导入。';
  return '';
});
const ready = computed(
  () =>
    !!selected.value &&
    !fileError.value &&
    !busy.value &&
    !finished.value &&
    (!confirmed.value || accepted.value),
);
watch(
  [scope, mode, selected],
  () => {
    result.value = undefined;
    accepted.value = false;
    error.value = '';
  },
  { flush: 'sync' },
);

function pickFile() {
  if (!picker.value) return;
  selected.value = picker.value.files?.[0];
  picker.value.value = '';
}
function template() {
  const body = '\uFEFFtypeCode,label,value,sortNo,status,remark\r\n';
  download(
    new Blob([body], { type: 'text/csv;charset=utf-8' }),
    'dict-' + props.type.typeCode + '-template.csv',
  );
}
async function submit() {
  if (!ready.value || !selected.value) return;
  busy.value = true;
  result.value = undefined;
  error.value = '';
  try {
    const response = await importDictCsv(
      selected.value,
      mode.value === 'upsert',
      scope.value === 'current' ? props.type.typeCode : undefined,
    );
    if (
      !response?.totalRows ||
      !Array.isArray(response.errors) ||
      (!response.failureCount &&
        response.successCount + response.updateCount !== response.totalRows)
    )
      throw new Error('导入结果不完整，请刷新列表核对。');
    result.value = response;
    if (!response.failureCount) {
      await store.refreshAfterWrite();
      emit('imported');
    }
  } catch (cause) {
    error.value = errorMessage(cause, '未能确认导入结果，请刷新列表后核对。');
  } finally {
    busy.value = false;
  }
}
</script>
<template>
  <LxDialog
    :open="true"
    title="导入字典 CSV"
    :description="type.typeName + '（' + type.typeCode + '）'"
    width="640px"
    :dismissible="!busy"
    :close-on-outside="false"
    @update:open="
      (open) => {
        if (!open && !busy) emit('close');
      }
    "
  >
    <div class="import">
      <section class="guide">
        <LxButton size="sm" :disabled="busy" @click="template">下载空白模板</LxButton>
        <p>
          使用 UTF-8 编码，最多 1000 行、1
          MiB。首行为表头，按顺序填写类型编码、标签、值、排序、状态和备注。
        </p>
        <p>
          类型须已存在。排序留空为 0，状态填 ACTIVE 或
          DISABLED，留空为启用。有错误时整份文件不写入。
        </p>
      </section>
      <div class="file-choice">
        <input
          ref="picker"
          type="file"
          aria-label="CSV 文件"
          hidden
          accept=".csv,text/csv"
          :disabled="busy"
          @change="pickFile"
        />
        <LxButton :disabled="busy" @click="picker?.click()">选择 CSV 文件</LxButton>
        <span role="status">{{ selected?.name ?? '尚未选择文件' }}</span>
      </div>
      <p v-if="fileError" role="alert">{{ fileError }}</p>
      <div class="choices">
        <label
          >导入范围
          <LxSelect
            v-model="scope"
            label="导入范围"
            :disabled="busy || finished"
            :options="[
              { value: 'current', label: '仅当前类型' },
              { value: 'multiple', label: '文件内各类型' },
            ]"
          />
        </label>
        <label
          >导入模式
          <LxSelect
            v-model="mode"
            label="导入模式"
            :disabled="busy || finished"
            :options="[
              { value: 'create', label: '仅新增' },
              { value: 'upsert', label: '新增 + 更新' },
            ]"
          />
        </label>
      </div>
      <p v-if="scope === 'current'">
        每行第一列都应填写 <code>{{ type.typeCode }}</code>。
      </p>
      <label v-if="confirmed && !finished" class="warning">
        <input v-model="accepted" :disabled="busy" aria-label="确认导入范围" type="checkbox" />
        <span
          >我已核对{{ scope === 'multiple' ? '文件内所有类型' : '当前类型' }}的全局变更。{{
            mode === 'upsert' ? '同类型同值的记录将按文件覆盖标签、排序、状态和备注。' : ''
          }}</span
        >
      </label>
      <p v-if="error" role="alert">{{ error }}</p>
      <section v-if="result" :role="result.failureCount ? 'alert' : 'status'" class="result">
        <strong>{{ result.failureCount ? '校验未通过，整份文件未写入' : '导入完成' }}</strong>
        <p>
          总计 {{ result.totalRows }} 行，新增 {{ result.successCount }}，更新
          {{ result.updateCount }}，失败 {{ result.failureCount }}。
        </p>
        <ul v-if="result.errors.length">
          <li v-for="entry in result.errors" :key="entry.rowNumber">
            第 {{ entry.rowNumber }} 行 · {{ entry.message }}
          </li>
        </ul>
        <p v-if="finished && store.typesFailed">
          列表读取失败。请关闭弹窗并重新加载，无需重复导入。
        </p>
      </section>
    </div>
    <template #footer>
      <LxButton :disabled="busy" variant="ghost" @click="emit('close')">关闭</LxButton>
      <LxButton
        v-if="!finished"
        :disabled="!ready"
        :loading="busy"
        variant="primary"
        @click="submit"
        >开始导入</LxButton
      >
    </template>
  </LxDialog>
</template>
<style scoped lang="scss">
.file-choice {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: var(--c-s2);
}
.file-choice span {
  overflow-wrap: anywhere;
  min-width: 0;
}
.import,
.choices,
label {
  display: grid;
  grid-template-columns: minmax(0, 1fr);
  gap: var(--c-s3);
  color: var(--c-ink-700);
  font-size: var(--c-text-md);
  line-height: 1.6;
  overflow-wrap: anywhere;
}
p,
ul {
  margin: 0;
}
label {
  gap: var(--c-s1);
}
input {
  max-width: 100%;
  min-width: 0;
}
.guide,
.warning,
.result,
[role='alert'] {
  border-radius: var(--c-r-sm);
  padding: var(--c-s3);
}
.guide,
.result {
  background: var(--c-sunken);
}
.guide :deep(button) {
  float: right;
  margin-left: var(--c-s2);
}
.warning {
  display: flex;
  align-items: baseline;
  gap: var(--c-s2);
  background: var(--c-warning-bg);
  color: var(--c-warning-fg);
}
.warning input {
  flex: none;
}
[role='alert'] {
  background: var(--c-danger-bg);
  color: var(--c-danger-fg);
}
ul {
  max-height: 170px;
  overflow-y: auto;
  padding-left: var(--c-s5);
}
@media (min-width: 560px) {
  .choices {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}
</style>
