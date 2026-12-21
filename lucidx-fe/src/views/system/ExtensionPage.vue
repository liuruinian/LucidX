<script lang="ts" setup>
import LxPageHeader from '@/components/patterns/LxPageHeader.vue';
import LxButton from '@/components/ui/LxButton.vue';

defineOptions({ name: 'ExtensionPage' });

defineProps<{ title: string; subtitle: string; busy: boolean; error: string }>();

defineEmits<{ refresh: [] }>();
</script>

<template>
  <section :aria-busy="busy" class="extension-page">
    <LxPageHeader :subtitle="subtitle" :title="title">
      <template #actions>
        <LxButton :disabled="busy" @click="$emit('refresh')">刷新</LxButton>
      </template>
    </LxPageHeader>
    <p v-if="error" role="alert">{{ error }}</p>
    <fieldset :disabled="busy">
      <slot />
    </fieldset>
  </section>
</template>

<style lang="scss">
.extension-page {
  display: grid;
  min-width: 0;
  gap: var(--c-s4);
  color: var(--c-ink-900);

  > fieldset {
    display: grid;
    min-width: 0;
    gap: var(--c-s4);
    margin: 0;
    padding: 0;
    border: 0;
  }

  h2,
  h3,
  p {
    margin: 0;
  }

  h2 {
    font-size: var(--c-text-xl);
  }

  h3 {
    font-size: var(--c-text-lg);
  }

  p {
    color: var(--c-ink-600);
    line-height: 1.6;
  }

  [role='alert'] {
    color: var(--c-danger-fg);
    overflow-wrap: anywhere;
  }

  .panel,
  .columns {
    display: grid;
    min-width: 0;
    gap: var(--c-s4);
  }

  .columns {
    grid-template-columns: repeat(auto-fit, minmax(min(100%, 24rem), 1fr));
  }

  .panel {
    align-content: start;
    padding: var(--c-s5);
    border: 1px solid var(--c-line);
    border-radius: var(--c-r-md);
    background: var(--c-paper);
  }

  .fields,
  .actions,
  .entry {
    display: flex;
    flex-wrap: wrap;
    gap: var(--c-s3);
    align-items: center;
    min-width: 0;
  }

  .fields {
    align-items: flex-end;

    > label,
    > .field {
      display: grid;
      flex: 1 1 9rem;
      min-width: 0;
      gap: var(--c-s2);
      font-size: var(--c-text-md);
    }
  }

  .entry {
    justify-content: space-between;
    padding-block: var(--c-s3);
    overflow-wrap: anywhere;
    border-top: 1px solid var(--c-line);
  }

  .summary {
    padding: var(--c-s3) var(--c-s4);
    overflow-wrap: anywhere;
    background: var(--c-brand-50);
    border-radius: var(--c-r-sm);
    color: var(--c-brand-800);
  }

  .editor,
  select {
    max-width: 100%;
    padding: var(--c-s2);
    border: 1px solid var(--c-line-strong);
    border-radius: var(--c-r-sm);
    background: var(--c-paper);
    color: var(--c-ink-900);
    font-size: var(--c-text-md);
  }

  .editor {
    margin: 0;
    white-space: pre-wrap;
    overflow-wrap: anywhere;
    line-height: 1.7;
    resize: vertical;
  }
}
</style>
