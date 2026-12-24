<script lang="ts" setup>
import { computed, onMounted, ref } from 'vue';

import { deleteFile, downloadFile, getFiles, uploadFile } from '@/api/saas';
import { type LxColumn, LxDataTable, LxPagination } from '@/components/data';
import LxPageHeader from '@/components/patterns/LxPageHeader.vue';
import LxButton from '@/components/ui/LxButton.vue';
import LxDialog from '@/components/ui/LxDialog.vue';
import { useTable } from '@/composables/useTable';
import { toast } from '@/composables/useToast';
import { saveAttachment } from '@/shared/download';
import type { StoredFile } from '@/types/saas';

defineOptions({ name: 'FileView' });

const columns: LxColumn<StoredFile>[] = [
  {
    id: 'name',
    header: '文件名',
    key: 'fileName',
    width: 'long',
    sortable: true,
    sortField: 'file_name',
  },
  {
    id: 'type',
    header: '文件类型',
    key: 'mediaType',
    width: 'medium',
    sortable: true,
    sortField: 'media_type',
  },
  {
    id: 'size',
    header: '大小',
    value: fileSize,
    align: 'right',
    width: 'medium',
    sortable: true,
    sortField: 'byte_size',
  },
  { id: 'digest', header: 'SHA-256', slot: 'digest', mono: true, width: 'wide' },
  { id: 'actions', header: '操作', slot: 'actions', width: 'auto' },
];

const { rows, pageNum, pageSize, total, loading, error, sorts, load, changeSort } = useTable({
  urlKey: 'file',
  fetchData: getFiles,
});
const picker = ref<HTMLInputElement>();
const loadError = computed(() =>
  error.value instanceof Error ? error.value.message : error.value ? '加载文件失败，请重试' : '',
);
const pending = ref<StoredFile>();
const deleteError = ref('');
const deleting = ref(false);
const uploading = ref(false);
const downloading = ref('');

function fileSize(file: StoredFile) {
  const size = Number(file.byteSize);
  if (size < 1024) {
    return `${size} B`;
  }
  return size < 1024 * 1024
    ? `${(size / 1024).toFixed(1)} KiB`
    : `${(size / 1024 / 1024).toFixed(2)} MiB`;
}

async function refresh() {
  try {
    await load();
  } catch {
    // useTable 保留最新错误，模板提供重试入口。
  }
}

async function upload() {
  const input = picker.value;
  const file = input?.files?.[0];
  if (!input || !file || uploading.value) {
    return;
  }
  input.value = '';
  uploading.value = true;
  try {
    await uploadFile(file);
    toast('上传成功', { type: 'success' });
    pageNum.value = 1;
    await refresh();
  } catch (cause) {
    toast(cause instanceof Error ? cause.message : '上传失败', { type: 'error' });
  } finally {
    uploading.value = false;
  }
}

async function download(file: StoredFile) {
  if (downloading.value) {
    return;
  }
  downloading.value = file.id;
  try {
    const blob = await downloadFile(file.id);
    saveAttachment(blob, file.fileName);
  } catch (cause) {
    toast(cause instanceof Error ? cause.message : '下载失败', { type: 'error' });
  } finally {
    downloading.value = '';
  }
}

function confirmDelete(file: StoredFile) {
  deleteError.value = '';
  pending.value = file;
}

async function remove() {
  if (!pending.value || deleting.value) {
    return;
  }
  deleting.value = true;
  try {
    await deleteFile(pending.value.id);
    pending.value = undefined;
    if (rows.value.length === 1 && pageNum.value > 1) {
      pageNum.value -= 1;
    }
    await refresh();
  } catch (cause) {
    deleteError.value = cause instanceof Error ? cause.message : '删除失败';
  } finally {
    deleting.value = false;
  }
}

onMounted(refresh);
</script>

<template>
  <section class="files">
    <LxPageHeader
      subtitle="支持 UTF-8 文本、PNG 与 JPEG。每个文件最多 4 MiB，图片最多 400 万像素。"
      title="文件管理"
    >
      <template #actions>
        <LxButton :disabled="loading" @click="refresh">刷新</LxButton>
        <div v-perm="'system:file:upload'">
          <input
            ref="picker"
            accept=".txt,.png,.jpg,.jpeg"
            aria-label="选择文件"
            hidden
            type="file"
            @change="upload"
          />
          <LxButton :loading="uploading" variant="primary" @click="picker?.click()"
            >上传文件</LxButton
          >
        </div>
      </template>
    </LxPageHeader>
    <p v-if="loadError" role="alert">{{ loadError }}</p>
    <LxDataTable
      v-else
      :columns="columns"
      :loading="loading"
      :row-key="(row: StoredFile) => row.id"
      :rows="rows"
      empty-text="暂无文件"
      label="文件列表"
      :sorts="sorts"
      scroll-memory-key="file"
      @sort-change="changeSort"
    >
      <template #digest="{ row }">
        <details>
          <summary>{{ row.sha256.slice(0, 12) }}…</summary>
          <code>{{ row.sha256 }}</code>
        </details>
      </template>
      <template #actions="{ row }">
        <LxButton
          v-perm="'system:file:download'"
          :disabled="!!downloading"
          :loading="downloading === row.id"
          size="sm"
          variant="ghost"
          @click="download(row)"
          >下载</LxButton
        >
        <LxButton
          v-perm="'system:file:delete'"
          size="sm"
          variant="danger"
          @click="confirmDelete(row)"
          >删除</LxButton
        >
      </template>
    </LxDataTable>
    <LxPagination v-model:page="pageNum" v-model:size="pageSize" :total="total" @change="refresh" />
    <LxDialog
      :dismissible="!deleting"
      :open="!!pending"
      title="删除文件"
      @update:open="!$event && (pending = undefined)"
    >
      <p>确认删除「{{ pending?.fileName }}」？删除后无法再下载。</p>
      <p v-if="deleteError" role="alert">{{ deleteError }}</p>
      <template #footer>
        <LxButton :disabled="deleting" variant="ghost" @click="pending = undefined">取消</LxButton>
        <LxButton :loading="deleting" variant="danger" @click="remove">确认删除</LxButton>
      </template>
    </LxDialog>
  </section>
</template>

<style lang="scss" scoped>
.files {
  display: grid;
  min-width: 0;
  gap: var(--c-s4);

  code {
    white-space: normal;
    overflow-wrap: anywhere;
  }

  summary {
    cursor: pointer;
  }

  [role='alert'] {
    color: var(--c-danger-fg);
  }
}
</style>
