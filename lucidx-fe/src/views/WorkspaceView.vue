<script setup lang="ts">
import LxEmptyState from '@/components/patterns/LxEmptyState.vue';
import LxPageHeader from '@/components/patterns/LxPageHeader.vue';
</script>

<template>
  <div class="workspace-view">
    <LxPageHeader title="工作台" subtitle="动态路由、侧栏与刷新重建骨架已就绪。" />
    <LxEmptyState
      title="欢迎使用 LucidX"
      description="从左侧菜单进入动态页面，或打开设计系统预览查看主题令牌。"
    />
  </div>
</template>

<style scoped lang="scss">
.workspace-view {
  display: grid;
  gap: var(--c-s4);
}
</style>
