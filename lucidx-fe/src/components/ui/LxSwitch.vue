<script setup lang="ts">
import { SwitchRoot, SwitchThumb } from 'reka-ui';

withDefaults(
  defineProps<{
    label: string;
    disabled?: boolean;
  }>(),
  { disabled: false },
);

const model = defineModel<boolean>({ default: false });

defineOptions({ name: 'LxSwitch' });
</script>

<template>
  <SwitchRoot v-model="model" :disabled="disabled" :aria-label="label" class="lx-switch">
    <SwitchThumb class="lx-switch__thumb" />
  </SwitchRoot>
</template>

<style scoped lang="scss">
.lx-switch {
  display: inline-flex;
  width: 36px;
  height: 22px;
  padding: 2px;
  flex-shrink: 0;
  align-items: center;
  border: 1px solid var(--c-line-strong);
  border-radius: var(--c-r-pill);
  background: var(--c-sunken);
  cursor: pointer;
  transition:
    background-color var(--c-dur-fast) var(--c-ease),
    border-color var(--c-dur-fast) var(--c-ease);

  &:focus-visible {
    outline: 2px solid var(--c-brand-500);
    outline-offset: 2px;
  }

  &[data-state='checked'] {
    background: var(--c-brand-600);
    border-color: var(--c-brand-600);
  }

  &:disabled {
    cursor: not-allowed;
    opacity: 0.5;
  }
}

.lx-switch__thumb {
  display: block;
  width: 16px;
  height: 16px;
  border-radius: 50%;
  background: var(--c-paper);
  box-shadow: var(--c-e1);
  transition: transform var(--c-dur-fast) var(--c-ease);

  &[data-state='checked'] {
    transform: translateX(14px);
  }
}

@media (pointer: coarse) {
  .lx-switch {
    position: relative;

    &::before {
      position: absolute;
      inset: -11px -4px;
      content: '';
    }
  }
}
</style>
