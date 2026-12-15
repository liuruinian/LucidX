<script setup lang="ts">
import LxButton from '@/components/ui/LxButton.vue';

withDefaults(
  defineProps<{
    loading?: boolean;
    submitText?: string;
    resetText?: string;
  }>(),
  {
    loading: false,
    submitText: '查询',
    resetText: '重置',
  },
);

const emit = defineEmits<{ search: []; reset: [] }>();

defineOptions({ name: 'LxFilterBar' });
</script>

<template>
  <form class="lx-filter-bar" @submit.prevent="emit('search')">
    <div class="lx-filter-bar__fields">
      <slot />
    </div>
    <div class="lx-filter-bar__actions">
      <slot name="actions" />
      <LxButton type="submit" variant="primary" :loading="loading">{{ submitText }}</LxButton>
      <LxButton type="button" variant="ghost" :disabled="loading" @click="emit('reset')">
        {{ resetText }}
      </LxButton>
    </div>
  </form>
</template>

<style scoped lang="scss">
.lx-filter-bar {
  display: flex;
  padding: var(--c-s4) var(--c-s5);
  flex-wrap: wrap;
  align-items: flex-end;
  gap: var(--c-s3) var(--c-s4);
  border: 1px solid var(--c-line);
  border-radius: var(--c-r-md);
  background: var(--c-paper);

  &__fields {
    display: grid;
    min-width: 0;
    flex: 1;
    grid-template-columns: repeat(4, minmax(160px, 1fr));
    gap: var(--c-s3) var(--c-s4);
  }

  &__actions {
    display: flex;
    margin-left: auto;
    align-items: center;
    gap: var(--c-s2);
  }
}

@media (max-width: 1279px) {
  .lx-filter-bar__fields {
    grid-template-columns: repeat(3, minmax(150px, 1fr));
  }
}

@media (max-width: 1023px) {
  .lx-filter-bar__fields {
    grid-template-columns: repeat(2, minmax(140px, 1fr));
  }
}

@media (max-width: 767px) {
  .lx-filter-bar {
    align-items: stretch;
    padding: var(--c-s4);
  }

  .lx-filter-bar__fields {
    flex-basis: 100%;
    grid-template-columns: minmax(0, 1fr);
  }

  .lx-filter-bar__actions {
    width: 100%;
    margin-left: 0;
  }
}
</style>
