<script lang="ts" setup>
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
    <LxPageHeader :subtitle="`路由编码：${resourceCode}`" :title="title" />
    <LxEmptyState
      description="动态路由已注册并命中；业务页面将在 S4-7 替换此占位内容。"
      title="页面待接入"
    />
  </div>
</template>

<style lang="scss" scoped>
.route-placeholder {
  display: grid;
  gap: var(--c-s4);
}
</style>
