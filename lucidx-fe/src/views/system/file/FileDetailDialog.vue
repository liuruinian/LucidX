<script lang="ts" setup>
import { onMounted, ref } from 'vue';
import { getFile } from '@/api/saas';
import LxButton from '@/components/ui/LxButton.vue';
import LxDialog from '@/components/ui/LxDialog.vue';
import type { StoredFile } from '@/types/saas';

const props = defineProps<{ file: StoredFile }>();
const emit = defineEmits<{ close: [] }>();
const detail = ref<StoredFile>();
const loading = ref(true);
const error = ref('');

onMounted(async () => {
  try {
    detail.value = await getFile(props.file.id);
  } catch (cause) {
    error.value = cause instanceof Error ? cause.message : '文件详情加载失败，请重试';
  } finally {
    loading.value = false;
  }
});

function close() {
  emit('close');
}

defineOptions({ name: 'FileDetailDialog' });
</script>

<template>
  <LxDialog
    :open="true"
    description="仅展示文件元数据，不包含存储路径或对象键。"
    title="文件详情"
    width="640px"
    @update:open="!$event && close()"
  >
    <p v-if="loading" role="status">正在读取文件详情…</p>
    <div v-else-if="error" class="dialog-error" role="alert">
      <span>{{ error }}</span>
      <LxButton size="sm" variant="secondary" @click="close">关闭</LxButton>
    </div>
    <dl v-else-if="detail" class="detail-grid">
      <div>
        <dt>文件名</dt>
        <dd>{{ detail.fileName }}</dd>
      </div>
      <div>
        <dt>文件类型</dt>
        <dd>{{ detail.mediaType }}</dd>
      </div>
      <div>
        <dt>大小</dt>
        <dd>{{ detail.byteSize }} 字节</dd>
      </div>
      <div class="detail-grid__wide">
        <dt>SHA-256</dt>
        <dd>{{ detail.sha256 }}</dd>
      </div>
    </dl>
    <template #footer>
      <LxButton variant="ghost" @click="close">关闭</LxButton>
    </template>
  </LxDialog>
</template>

<style lang="scss" scoped>
.detail-grid {
  display: grid;
  margin: 0;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: var(--c-s4);

  > div {
    min-width: 0;
  }

  dt {
    margin: 0 0 var(--c-s1);
    color: var(--c-ink-500);
    font-size: var(--c-text-sm);
  }

  dd {
    margin: 0;
    overflow-wrap: anywhere;
    color: var(--c-ink-900);
    font-family: var(--c-font-mono);
    font-size: var(--c-text-md);
  }

  &__wide {
    grid-column: 1 / -1;
  }
}

.dialog-error {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--c-s3);
  color: var(--c-danger-fg);
}

@media (max-width: 480px) {
  .detail-grid {
    grid-template-columns: minmax(0, 1fr);
  }
}
</style>
