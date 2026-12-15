<script setup lang="ts">
import { computed } from 'vue';
import { useRoute } from 'vue-router';
import LxEmptyState from '@/components/patterns/LxEmptyState.vue';
import LxPageHeader from '@/components/patterns/LxPageHeader.vue';

const route = useRoute();
const title = computed(() => String(route.meta.title ?? '页面'));
const resourceCode = computed(() => String(route.meta.resourceCode ?? route.name ?? route.path));
</script>

<template>
  <div class="route-placeholder">
    <LxPageHeader :title="title" :subtitle="`路由编码：${resourceCode}`" />
    <LxEmptyState
      title="页面待接入"
      description="动态路由已注册并命中；业务页面将在 S4-7 替换此占位内容。"
    />
  </div>
</template>

<style scoped lang="scss">
.route-placeholder {
  display: grid;
  gap: var(--c-s4);
}
</style>
