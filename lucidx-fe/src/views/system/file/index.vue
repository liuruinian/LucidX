<script lang="ts" setup>
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue';
import { deleteFile, downloadFile, getFiles, uploadFile } from '@/api/saas';
import { type LxColumn, LxDataTable, LxPagination } from '@/components/data';
import LxFilterBar from '@/components/data/LxFilterBar.vue';
import LxPageHeader from '@/components/patterns/LxPageHeader.vue';
import LxButton from '@/components/ui/LxButton.vue';
import LxDialog from '@/components/ui/LxDialog.vue';
import LxInput from '@/components/ui/LxInput.vue';
import LxSelect from '@/components/ui/LxSelect.vue';
import { useTable } from '@/composables/useTable';
import { toast } from '@/composables/useToast';
import { saveAttachment } from '@/shared/download';
import type { StoredFile } from '@/types/saas';
import FileDetailDialog from './FileDetailDialog.vue';
import FilePreviewDialog from './FilePreviewDialog.vue';

defineOptions({ name: 'FileView' });

const TYPE_OPTIONS = [
  { value: '', label: '全部类型' },
  { value: 'text/plain', label: 'UTF-8 文本' },
  { value: 'image/png', label: 'PNG 图片' },
  { value: 'image/jpeg', label: 'JPEG 图片' },
];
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

const {
  rows,
  pageNum,
  pageSize,
  total,
  loading,
  error,
  filters,
  sorts,
  load,
  applyFilters,
  changeSort,
} = useTable<StoredFile>({ urlKey: 'file', fetchData: getFiles });
const keyword = ref(String(filters.value.keyword ?? ''));
const mediaType = ref(String(filters.value.mediaType ?? ''));
const picker = ref<HTMLInputElement>();
const pending = ref<StoredFile>();
const detailTarget = ref<StoredFile>();
const previewTarget = ref<StoredFile>();
const deleteError = ref('');
const deleting = ref(false);
const downloading = ref('');
const selectedFile = ref<File | null>(null);
const uploading = ref(false);
const uploadProgress = ref(0);
const uploadError = ref('');
const uploadController = ref<AbortController | null>(null);

watch(
  filters,
  (current) => {
    keyword.value = String(current.keyword ?? '');
    mediaType.value = String(current.mediaType ?? '');
  },
  { deep: true },
);

const loadError = computed(() =>
  error.value instanceof Error ? error.value.message : error.value ? '加载文件失败，请重试' : '',
);
const hasFilters = computed(() =>
  Boolean(
    String(filters.value.keyword ?? '').trim() || String(filters.value.mediaType ?? '').trim(),
  ),
);
const emptyText = computed(() =>
  hasFilters.value ? '没有匹配的文件，请调整筛选条件' : '暂无文件',
);

function fileSize(file: StoredFile) {
  const size = Number(file.byteSize);
  if (size < 1024) return `${size} B`;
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

async function search(reset = false) {
  if (reset) {
    keyword.value = '';
    mediaType.value = '';
  }
  const nextKeyword = keyword.value.trim();
  const nextMediaType = mediaType.value.trim();
  try {
    await applyFilters({
      ...(nextKeyword ? { keyword: nextKeyword } : {}),
      ...(nextMediaType ? { mediaType: nextMediaType } : {}),
    });
  } catch {
    // useTable 保留最近一次已提交条件和错误，模板提供重试入口。
  }
}

function selectFile() {
  const input = picker.value;
  const file = input?.files?.[0];
  if (!input || !file || uploading.value) return;
  input.value = '';
  selectedFile.value = file;
  uploadProgress.value = 0;
  uploadError.value = '';
  void startUpload();
}

async function startUpload() {
  const file = selectedFile.value;
  if (!file || uploading.value) return;
  const controller = new AbortController();
  uploadController.value = controller;
  uploading.value = true;
  uploadProgress.value = 0;
  uploadError.value = '';
  try {
    await uploadFile(file, {
      signal: controller.signal,
      onProgress: (percent) => {
        uploadProgress.value = percent;
      },
    });
    uploadProgress.value = 100;
    selectedFile.value = null;
    toast('上传成功', { type: 'success' });
    pageNum.value = 1;
    await refresh();
  } catch (cause) {
    uploadError.value = controller.signal.aborted
      ? '上传已取消'
      : cause instanceof Error
        ? cause.message
        : '上传失败，请重试';
  } finally {
    uploading.value = false;
    uploadController.value = null;
  }
}

function cancelUpload() {
  uploadController.value?.abort();
}

async function download(file: StoredFile) {
  if (downloading.value) return;
  downloading.value = file.id;
  try {
    saveAttachment(await downloadFile(file.id), file.fileName);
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
  if (!pending.value || deleting.value) return;
  deleting.value = true;
  try {
    await deleteFile(pending.value.id);
    pending.value = undefined;
    if (rows.value.length === 1 && pageNum.value > 1) pageNum.value -= 1;
    await refresh();
  } catch (cause) {
    deleteError.value = cause instanceof Error ? cause.message : '删除失败';
  } finally {
    deleting.value = false;
  }
}

onBeforeUnmount(() => uploadController.value?.abort());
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
            @change="selectFile"
          />
          <LxButton :loading="uploading" variant="primary" @click="picker?.click()">
            上传文件
          </LxButton>
        </div>
      </template>
    </LxPageHeader>

    <LxFilterBar :loading="loading" @reset="search(true)" @search="search()">
      <LxInput
        v-model="keyword"
        aria-label="文件关键字"
        clearable
        maxlength="128"
        placeholder="按文件名搜索"
      />
      <LxSelect v-model="mediaType" :options="TYPE_OPTIONS" label="文件类型" />
    </LxFilterBar>

    <section v-if="selectedFile" aria-label="上传进度" class="upload-panel">
      <div class="upload-panel__header">
        <strong>{{ selectedFile.name }}</strong>
        <span>{{ uploadProgress }}%</span>
      </div>
      <progress :value="uploadProgress" max="100" aria-label="文件上传进度">
        {{ uploadProgress }}%
      </progress>
      <p v-if="uploadError" class="upload-panel__error" role="alert">{{ uploadError }}</p>
      <div class="upload-panel__actions">
        <LxButton v-if="uploading" size="sm" variant="secondary" @click="cancelUpload">
          取消上传
        </LxButton>
        <LxButton v-else-if="uploadError" size="sm" variant="primary" @click="startUpload">
          重试上传
        </LxButton>
      </div>
    </section>

    <div v-if="loadError" class="page-error" role="alert">
      <span>{{ loadError }}</span>
      <LxButton size="sm" variant="secondary" @click="refresh">重新加载</LxButton>
    </div>
    <template v-else>
      <LxDataTable
        :columns="columns"
        :loading="loading"
        :row-key="(row: StoredFile) => row.id"
        :rows="rows"
        :filtered="hasFilters"
        :empty-text="emptyText"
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
          <LxButton size="sm" variant="ghost" @click="detailTarget = row">详情</LxButton>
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
            v-perm="'system:file:download'"
            size="sm"
            variant="ghost"
            @click="previewTarget = row"
            >预览</LxButton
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
      <LxPagination
        v-if="Number(total) > 0"
        v-model:page="pageNum"
        v-model:size="pageSize"
        :total="total"
        @change="refresh"
      />
    </template>

    <FileDetailDialog v-if="detailTarget" :file="detailTarget" @close="detailTarget = undefined" />
    <FilePreviewDialog
      v-if="previewTarget"
      :file="previewTarget"
      @close="previewTarget = undefined"
    />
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

.upload-panel {
  display: grid;
  padding: var(--c-s4);
  gap: var(--c-s2);
  border: 1px solid var(--c-line);
  border-radius: var(--c-r-md);
  background: var(--c-sunken);

  &__header {
    display: flex;
    flex-wrap: wrap;
    align-items: center;
    justify-content: space-between;
    gap: var(--c-s2);
    color: var(--c-ink-700);
    font-size: var(--c-text-md);
  }

  progress {
    width: 100%;
    height: var(--c-s2);
    accent-color: var(--c-brand-600);
  }

  &__error {
    margin: 0;
    color: var(--c-danger-fg);
    font-size: var(--c-text-md);
  }

  &__actions {
    display: flex;
    justify-content: flex-end;
    gap: var(--c-s2);
  }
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
}

@media (max-width: 640px) {
  .page-error {
    align-items: flex-start;
    flex-direction: column;
  }
}
</style>
