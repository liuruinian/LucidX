<script setup lang="ts">
withDefaults(
  defineProps<{
    title: string;
    subtitle?: string;
    showBack?: boolean;
  }>(),
  { subtitle: undefined, showBack: false },
);

const emit = defineEmits<{ back: [] }>();

defineOptions({ name: 'LxPageHeader' });
</script>

<template>
  <header class="lx-page-header">
    <div class="lx-page-header__main">
      <button
        v-if="showBack"
        type="button"
        class="lx-page-header__back"
        aria-label="返回"
        @click="emit('back')"
      >
        ‹
      </button>
      <div class="lx-page-header__text">
        <h1 class="lx-page-header__title">{{ title }}</h1>
        <p v-if="subtitle" class="lx-page-header__subtitle">{{ subtitle }}</p>
      </div>
      <div v-if="$slots.meta" class="lx-page-header__meta">
        <slot name="meta" />
      </div>
    </div>
    <div v-if="$slots.actions" class="lx-page-header__actions">
      <slot name="actions" />
    </div>
    <div v-if="$slots.tabs" class="lx-page-header__tabs" role="tablist">
      <slot name="tabs" />
    </div>
  </header>
</template>

<style scoped lang="scss">
.lx-page-header {
  display: flex;
  min-height: 64px;
  padding-bottom: var(--c-s4);
  flex-wrap: wrap;
  align-items: flex-start;
  justify-content: space-between;
  gap: var(--c-s4);

  &__main {
    display: flex;
    min-width: 0;
    align-items: flex-start;
    gap: var(--c-s3);
  }

  &__text {
    min-width: 0;
  }

  &__back {
    display: inline-flex;
    width: var(--c-h-control-sm);
    height: var(--c-h-control-sm);
    margin-top: 2px;
    padding: 0;
    align-items: center;
    justify-content: center;
    border: 1px solid var(--c-line);
    border-radius: var(--c-r-sm);
    background: var(--c-paper);
    color: var(--c-ink-600);
    font-size: var(--c-text-xl);
    cursor: pointer;
  }

  &__title {
    margin: 0;
    color: var(--c-ink-900);
    font-size: var(--c-text-2xl);
    line-height: var(--c-lh-tight);
    font-weight: 600;
  }

  &__subtitle {
    display: -webkit-box;
    margin: var(--c-s1) 0 0;
    overflow: hidden;
    color: var(--c-ink-500);
    font-size: var(--c-text-md);
    line-height: var(--c-lh-snug);
    -webkit-box-orient: vertical;
    -webkit-line-clamp: 2;
  }

  &__meta {
    display: flex;
    margin-top: var(--c-s1);
    align-items: center;
    gap: var(--c-s2);
  }

  &__actions {
    display: flex;
    margin-left: auto;
    align-items: center;
    gap: var(--c-s2);
  }

  &__tabs {
    display: flex;
    width: 100%;
    align-items: center;
    gap: var(--c-s4);
    border-bottom: 1px solid var(--c-line);
  }
}
</style>
