<!-- lucidx-codegen:v1 system:asset -->
<script lang="ts" setup>
import { ref } from 'vue';
import LxFilterBar from '@/components/data/LxFilterBar.vue';
import LxInput from '@/components/ui/LxInput.vue';

defineOptions({ name: 'AssetFilter' });
defineProps<{ loading: boolean }>();
const emit = defineEmits<{ search: [code: string] }>();
const code = ref('');

function reset() {
  code.value = '';
  emit('search', '');
}
</script>

<template>
  <LxFilterBar :loading="loading" @reset="reset" @search="emit('search', code.trim())">
    <LxInput
      v-model="code"
      aria-label="筛选资产编号"
      maxlength="64"
      placeholder="按资产编号精确查找"
    />
  </LxFilterBar>
</template>
