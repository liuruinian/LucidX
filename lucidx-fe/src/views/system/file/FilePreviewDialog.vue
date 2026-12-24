<script lang="ts" setup>
import { onBeforeUnmount, onMounted, ref } from 'vue';
import { previewFile } from '@/api/saas';
import LxButton from '@/components/ui/LxButton.vue';
import LxDialog from '@/components/ui/LxDialog.vue';
import type { StoredFile } from '@/types/saas';

const props = defineProps<{ file: StoredFile }>();
const emit = defineEmits<{ close: [] }>();
const loading = ref(true);
const error = ref('');
const previewUrl = ref('');
const previewText = ref('');
const image = ref(false);

onMounted(async () => {
  try {
    const blob = await previewFile(props.file.id);
    previewUrl.value = URL.createObjectURL(blob);
    if (props.file.mediaType === 'text/plain') {
      previewText.value = await blob.text();
    } else if (props.file.mediaType === 'image/png' || props.file.mediaType === 'image/jpeg') {
      image.value = true;
    } else {
      throw new Error('文件类型不支持预览');
    }
  } catch (cause) {
    error.value = cause instanceof Error ? cause.message : '文件预览加载失败，请重试';
  } finally {
    loading.value = false;
  }
});

onBeforeUnmount(() => {
  if (previewUrl.value) URL.revokeObjectURL(previewUrl.value);
});

function close() {
  emit('close');
}

defineOptions({ name: 'FilePreviewDialog' });
</script>

<template>
  <LxDialog
    :open="true"
    description="文本按纯文本展示，图片仅渲染已验证的 PNG 或 JPEG。"
    title="文件预览"
    width="720px"
    @update:open="!$event && close()"
  >
    <p v-if="loading" role="status">正在读取文件预览…</p>
    <div v-else-if="error" class="preview-error" role="alert">
      <span>{{ error }}</span>
      <LxButton size="sm" variant="secondary" @click="close">关闭</LxButton>
    </div>
    <pre v-else-if="!image" class="text-preview">{{ previewText }}</pre>
    <img v-else :src="previewUrl" :alt="`${file.fileName} 预览`" class="image-preview" />
    <template #footer>
      <LxButton variant="ghost" @click="close">关闭</LxButton>
    </template>
  </LxDialog>
</template>

<style lang="scss" scoped>
.text-preview {
  max-height: 60dvh;
  margin: 0;
  overflow: auto;
  white-space: pre-wrap;
  overflow-wrap: anywhere;
  color: var(--c-ink-900);
  font-family: var(--c-font-mono);
  font-size: var(--c-text-md);
  line-height: var(--c-lh-relaxed);
}

.image-preview {
  display: block;
  max-width: 100%;
  max-height: 60dvh;
  margin: 0 auto;
  object-fit: contain;
}

.preview-error {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--c-s3);
  color: var(--c-danger-fg);
}
</style>
