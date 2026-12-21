<script lang="ts" setup>
import { onMounted, ref, watch } from 'vue';

import {
  downloadReport,
  loadReports,
  previewReport,
  publishReport,
  recordEntry,
} from '@/api/extensions';
import LxButton from '@/components/ui/LxButton.vue';
import LxDatePicker from '@/components/ui/LxDatePicker.vue';
import LxInput from '@/components/ui/LxInput.vue';
import { toast } from '@/composables/useToast';
import { saveAttachment } from '@/shared/download';
import { useAuthStore } from '@/stores/auth';
import type {
  ReportDefinition,
  ReportFormat,
  ReportPreview,
  ReportSummary,
} from '@/types/extensions';

import ExtensionPage from '../ExtensionPage.vue';
import { useExtensionAction } from '../useExtensionAction';
import ReportDesigner from './ReportDesigner.vue';

defineOptions({ name: 'ReportView' });

const formats: ReportFormat[] = ['XLSX', 'PDF', 'DOCX'];
const emptyEntry = { reference: '', bookedOn: '', category: '', amount: '', email: '' };

const { busy, error, run } = useExtensionAction();
const auth = useAuthStore();
const designs = ref<ReportSummary[]>([]);
const selected = ref('');
const from = ref('');
const to = ref('');
const preview = ref<ReportPreview>();
const entry = ref({ ...emptyEntry });
const revision = ref(0);

watch([selected, from, to], () => {
  preview.value = undefined;
});

async function refresh() {
  preview.value = undefined;
  designs.value = await loadReports();
  if (!designs.value.some((row) => row.id === selected.value)) {
    selected.value = designs.value[0]?.id ?? '';
  }
}

function publish(definition: ReportDefinition) {
  return run(async () => {
    selected.value = await publishReport(definition);
    revision.value += 1;
    toast('报表已保存', { type: 'success' });
    await refresh();
  });
}

function createEntry() {
  return run(async () => {
    const canWriteEmail = auth.hasPermission('system:report:field:email:write');
    const email = canWriteEmail ? entry.value.email.trim() || undefined : undefined;
    await recordEntry({ ...entry.value, email });
    entry.value = { ...emptyEntry };
    preview.value = undefined;
    toast('明细已登记', { type: 'success' });
  });
}

function period() {
  return { from: from.value || undefined, to: to.value || undefined };
}

function show() {
  return run(async () => {
    preview.value = undefined;
    preview.value = await previewReport(selected.value, period());
  });
}

function download(format: ReportFormat) {
  return run(async () => {
    const id = selected.value;
    const document = await downloadReport(id, format, period());
    saveAttachment(document, `report-${id}.${format.toLowerCase()}`);
  });
}

onMounted(() => run(refresh));
</script>

<template>
  <ExtensionPage
    :busy="busy"
    :error="error"
    subtitle="按入账日期查询台账。预览和导出均受数据范围、字段权限限制，每次最多 500 条。"
    title="经营报表"
    @refresh="run(refresh)"
  >
    <section class="panel">
      <h2>已保存报表</h2>
      <p v-if="!designs.length && !busy">暂无报表</p>
      <template v-if="designs.length">
        <div class="actions">
          <label v-for="design in designs" :key="design.id">
            <input v-model="selected" :value="design.id" name="report" type="radio" />
            <strong>{{ design.title }}</strong>
          </label>
        </div>
        <div class="fields">
          <label>起始日期<LxDatePicker v-model="from" :max="to" clearable /></label>
          <label>截止日期<LxDatePicker v-model="to" :min="from" clearable /></label>
          <LxButton variant="primary" @click="show">预览报表</LxButton>
          <div v-perm="'system:report:export'" class="actions">
            <LxButton v-for="format in formats" :key="format" @click="download(format)">
              导出 {{ format }}
            </LxButton>
          </div>
        </div>
      </template>
      <div v-if="preview?.rows.length" class="results">
        <table aria-label="报表预览">
          <thead>
            <tr>
              <th v-for="label in preview.headers" :key="label" scope="col">{{ label }}</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="(row, i) in preview.rows" :key="i">
              <td v-for="(cell, index) in row" :key="index">{{ cell }}</td>
            </tr>
          </tbody>
        </table>
      </div>
      <p v-else-if="preview">当前范围无明细</p>
    </section>
    <div class="columns">
      <ReportDesigner
        v-if="auth.hasPermission('system:report:design')"
        :key="revision"
        @publish="publish"
      />
      <form v-perm="'system:report:record'" class="panel" @submit.prevent="createEntry">
        <h2>新增台账明细</h2>
        <p>台账由当前企业的报表共用，单号不能重复。</p>
        <div class="fields">
          <label>台账单号<LxInput v-model="entry.reference" maxlength="32" required /></label>
          <label>入账日期<LxDatePicker v-model="entry.bookedOn" required /></label>
        </div>
        <div class="fields">
          <label>明细分类<LxInput v-model="entry.category" maxlength="32" required /></label>
          <label
            >明细金额<LxInput v-model="entry.amount" inputmode="decimal" maxlength="16" required
          /></label>
        </div>
        <div v-perm="'system:report:field:email:write'" class="fields">
          <label>联系邮箱<LxInput v-model="entry.email" maxlength="160" type="email" /></label>
        </div>
        <div class="actions">
          <LxButton type="submit" variant="primary">登记明细</LxButton>
        </div>
      </form>
    </div>
  </ExtensionPage>
</template>

<style lang="scss" scoped>
.results {
  overflow: auto;
  max-height: 28rem;

  table {
    width: 100%;
    border-collapse: collapse;
    font-size: var(--c-text-md);
    text-align: left;
  }

  td,
  th {
    padding: var(--c-s3);
    border-bottom: 1px solid var(--c-line);
    white-space: nowrap;
  }

  th {
    position: sticky;
    top: 0;
    background: var(--c-brand-50);
  }
}
</style>
