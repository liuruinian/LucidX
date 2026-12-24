<!-- lucidx-codegen:v1 system:asset -->
<script lang="ts" setup>
import { ref, watch } from 'vue';
import LxFilterBar from '@/components/data/LxFilterBar.vue';
import LxInput from '@/components/ui/LxInput.vue';

defineOptions({ name: 'AssetFilter' });
const props = defineProps<{ loading: boolean; code?: string }>();
const emit = defineEmits<{ search: [code: string] }>();
const localCode = ref(props.code ?? '');
watch(
  () => props.code,
  (value) => {
    localCode.value = value ?? '';
  },
  { immediate: true },
);

function reset() {
  localCode.value = '';
  emit('search', '');
}
</script>

<template>
  <LxFilterBar :loading="loading" @reset="reset" @search="emit('search', localCode.trim())">
    <LxInput
      v-model="localCode"
      aria-label="筛选资产编号"
      maxlength="64"
      placeholder="按资产编号精确查找"
    />
  </LxFilterBar>
</template>
