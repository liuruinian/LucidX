<!-- lucidx-codegen:v1 system:asset -->
<script lang="ts" setup>
import { computed, ref } from 'vue';

import { exportAssets, importAssets } from '@/api/saas';
import LxButton from '@/components/ui/LxButton.vue';
import LxDialog from '@/components/ui/LxDialog.vue';
import { toast } from '@/composables/useToast';
import { saveAttachment } from '@/shared/download';
import { useAuthStore } from '@/stores/auth';
import type { ImportReport, SheetFormat } from '@/types/saas';

defineOptions({ name: 'AssetTools' });

const props = defineProps<{ loading: boolean }>();
const emit = defineEmits<{ refresh: [] }>();

const auth = useAuthStore();
const mode = ref<'import' | 'export'>();
const selected = ref<File>();
const errors = ref<ImportReport['errors']>([]);
const error = ref('');
const pending = ref(false);

const disabled = computed(() => props.loading || pending.value);
const importing = computed(() => mode.value === 'import');

function resetReport() {
  error.value = '';
  errors.value = [];
}

function start(operation: 'import' | 'export') {
  resetReport();
  selected.value = undefined;
  mode.value = operation;
}

function close() {
  mode.value = undefined;
  selected.value = undefined;
  resetReport();
}

function select(event: Event) {
  resetReport();
  selected.value = (event.target as HTMLInputElement).files?.[0];
}

async function upload() {
  if (!selected.value || pending.value) {
    return;
  }

  resetReport();
  pending.value = true;
  try {
    const report = await importAssets(selected.value);
    if (report.errors.length) {
      errors.value = report.errors;
      return;
    }
    toast(`已导入 ${report.inserted} 条资产`, { type: 'success' });
    close();
    emit('refresh');
  } catch (cause) {
    error.value = cause instanceof Error ? cause.message : '导入失败';
  } finally {
    pending.value = false;
  }
}

async function download(format: SheetFormat) {
  if (pending.value) {
    return;
  }
  resetReport();
  pending.value = true;
  try {
    const blob = await exportAssets(format);
    saveAttachment(blob, `assets.${format.toLowerCase()}`);
    close();
  } catch (cause) {
    error.value = cause instanceof Error ? cause.message : '导出失败';
  } finally {
    pending.value = false;
  }
}
</script>

<template>
  <LxButton :disabled="disabled" @click="emit('refresh')">刷新</LxButton>
  <LxButton
    v-if="auth.hasPermission('system:asset:create')"
    v-perm="'system:asset:import'"
    :disabled="disabled"
    @click="start('import')"
    >导入资产</LxButton
  >
  <LxButton
    v-if="auth.hasPermission('system:asset:list')"
    v-perm="'system:asset:export'"
    :disabled="disabled"
    @click="start('export')"
    >导出资产</LxButton
  >
  <LxDialog
    :dismissible="!pending"
    :open="!!mode"
    :title="importing ? '导入资产' : '导出资产'"
    @update:open="!$event && close()"
  >
    <div v-if="importing" class="transfer">
      <p>支持 UTF-8 CSV 或单表 XLSX，最多 500 条、4 MiB。整批校验通过后才会写入。</p>
      <p>首行依次为 <code>code,name,quantity,enabled</code>。数量填整数，启用填 true 或 false。</p>
      <p>有邮箱写入权限时，可在最后追加 <code>email</code> 列。</p>
      <input
        accept=".csv,.xlsx"
        aria-label="资产数据文件"
        :disabled="pending"
        type="file"
        @change="select"
      />
      <div v-if="errors.length" role="alert">
        <strong>整批未写入，请修正以下行后重新上传。</strong>
        <ul>
          <li v-for="issue in errors" :key="issue.row">
            第 {{ issue.row }} 行，{{ issue.message }}
          </li>
        </ul>
      </div>
    </div>
    <div v-else class="transfer">
      <p>导出当前账号可查看且允许导出的全部资产，不受页面筛选影响。邮箱按当前权限隐藏或脱敏。</p>
      <p>如需在电子表格软件中打开，推荐 XLSX，可保留文本编号和前导零。</p>
    </div>
    <p v-if="error" role="alert">{{ error }}</p>
    <template #footer>
      <LxButton :disabled="pending" variant="ghost" @click="close">取消</LxButton>
      <LxButton
        v-if="importing"
        :disabled="!selected || !!errors.length"
        :loading="pending"
        variant="primary"
        @click="upload"
        >开始导入</LxButton
      >
      <template v-else>
        <LxButton :disabled="pending" @click="download('CSV')">下载 CSV</LxButton>
        <LxButton :loading="pending" variant="primary" @click="download('XLSX')"
          >下载 XLSX</LxButton
        >
      </template>
    </template>
  </LxDialog>
</template>

<style lang="scss" scoped>
.transfer {
  display: grid;
  gap: var(--c-s3);

  input {
    min-width: 0;
  }

  p {
    margin: 0;
  }

  ul {
    overflow-y: auto;
    max-height: 25vh;
  }
}

[role='alert'] {
  color: var(--c-danger-fg);
}
</style>
