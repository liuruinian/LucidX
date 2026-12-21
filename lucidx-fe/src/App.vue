<script lang="ts" setup>
import { dismissToast, toasts } from '@/composables/useToast';
</script>

<template>
  <RouterView />
  <div aria-atomic="false" aria-live="polite" class="toast-host">
    <div v-for="item in toasts" :key="item.id" :data-type="item.type" class="toast" role="status">
      <span>{{ item.message }}</span>
      <button aria-label="关闭提示" type="button" @click="dismissToast(item.id)">×</button>
    </div>
  </div>
</template>

<style lang="scss" scoped>
.toast-host {
  position: fixed;
  top: var(--c-s4);
  right: var(--c-s4);
  z-index: var(--c-z-toast);
  display: grid;
  width: min(360px, calc(100vw - var(--c-s8)));
  gap: var(--c-s2);
  pointer-events: none;
}

.toast {
  display: flex;
  padding: var(--c-s3) var(--c-s4);
  align-items: center;
  justify-content: space-between;
  gap: var(--c-s3);
  border: 1px solid var(--c-line);
  border-radius: var(--c-r-md);
  background: var(--c-paper);
  box-shadow: var(--c-e2);
  color: var(--c-ink-900);
  font-size: var(--c-text-md);
  pointer-events: auto;

  &[data-type='error'] {
    border-color: color-mix(in srgb, var(--c-danger-fg) 35%, var(--c-line));
  }

  &[data-type='success'] {
    border-color: color-mix(in srgb, var(--c-success-fg) 35%, var(--c-line));
  }

  button {
    width: 24px;
    height: 24px;
    padding: 0;
    border: 0;
    border-radius: var(--c-r-sm);
    background: transparent;
    color: var(--c-ink-500);
    cursor: pointer;
  }
}
</style>
