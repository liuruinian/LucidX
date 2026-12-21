<script lang="ts" setup>
import { useRouter } from 'vue-router';
import LxEmptyState from '@/components/patterns/LxEmptyState.vue';

const router = useRouter();
</script>

<template>
  <main class="not-found-view">
    <LxEmptyState
      action-text="返回工作台"
      description="页面不存在，或当前账号没有访问该路由的权限。"
      title="404"
      @action="router.push('/workspace')"
    />
  </main>
</template>

<style lang="scss" scoped>
.not-found-view {
  display: grid;
  min-height: 100vh;
  padding: var(--c-s6);
  place-items: center;
  background: var(--c-canvas);
}
</style>
