<script lang="ts" setup>
withDefaults(
  defineProps<{
    variant?: 'primary' | 'secondary' | 'ghost' | 'danger';
    size?: 'sm' | 'md' | 'lg';
    type?: 'button' | 'submit' | 'reset';
    loading?: boolean;
    disabled?: boolean;
    iconOnly?: boolean;
    block?: boolean;
  }>(),
  {
    variant: 'secondary',
    size: 'md',
    type: 'button',
    loading: false,
    disabled: false,
    iconOnly: false,
    block: false,
  },
);

defineOptions({ name: 'LxButton' });
</script>

<template>
  <button
    :aria-busy="loading || undefined"
    :class="[
      `lx-button--${variant}`,
      `lx-button--${size}`,
      { 'is-icon': iconOnly, 'is-block': block, 'is-loading': loading },
    ]"
    :data-size="size"
    :data-variant="variant"
    :disabled="disabled || loading"
    :type="type"
    class="lx-button"
  >
    <span v-if="loading" aria-hidden="true" class="lx-button__progress" />
    <slot />
    <Teleport v-if="loading" to="body">
      <span aria-atomic="true" aria-live="polite" class="lx-button__status" role="status"
        >正在处理</span
      >
    </Teleport>
  </button>
</template>

<style lang="scss" scoped>
.lx-button {
  position: relative;
  display: inline-flex;
  gap: var(--c-s2);
  align-items: center;
  justify-content: center;
  padding: 0 var(--c-s3);
  white-space: nowrap;
  border: 1px solid var(--c-line);
  border-radius: var(--c-r-sm);
  background: var(--c-paper);
  color: var(--c-ink-900);
  font-size: var(--c-text-md);
  font-weight: 500;
  cursor: pointer;
  transition:
    background-color var(--c-dur-fast) var(--c-ease),
    border-color var(--c-dur-fast) var(--c-ease),
    color var(--c-dur-fast) var(--c-ease);

  &:focus-visible {
    outline: 2px solid var(--c-brand-500);
    outline-offset: 2px;
  }

  &:disabled {
    background: var(--c-sunken);
    border-color: var(--c-line);
    color: var(--c-ink-400);
    cursor: not-allowed;
  }

  &:active:not(:disabled) {
    transform: translateY(0.5px);
  }

  &.is-block {
    width: 100%;
  }

  &.is-icon {
    width: var(--c-h-control);
    padding: 0;
  }

  &.is-loading {
    cursor: progress;

    :slotted(*) {
      opacity: 0;
    }
  }

  &--sm {
    height: var(--c-h-control-sm);
    padding: 0 var(--c-s2);
    font-size: var(--c-text-sm);

    &.is-icon {
      width: var(--c-h-control-sm);
    }
  }

  &--md {
    height: var(--c-h-control);
  }

  &--lg {
    height: var(--c-h-control-lg);
    padding: 0 var(--c-s4);
    font-size: var(--c-text-lg);

    &.is-icon {
      width: var(--c-h-control-lg);
    }
  }

  &--primary {
    background: var(--c-primary-bg);
    border-color: var(--c-primary-bg);
    color: var(--c-on-primary);
  }

  &--secondary {
    background: var(--c-paper);
    border-color: var(--c-control-border);
    color: var(--c-ink-700);
  }

  &--ghost {
    background: transparent;
    border-color: transparent;
    color: var(--c-ink-600);
  }

  &--danger {
    background: transparent;
    border-color: transparent;
    color: var(--c-danger-fg);
  }

  &__progress {
    position: absolute;
    top: 50%;
    left: 50%;
    width: 14px;
    height: 14px;
    margin: -7px 0 0 -7px;
    border: 2px solid currentColor;
    border-right-color: transparent;
    border-radius: 50%;
    animation: lx-button-spin 0.7s linear infinite;
  }

  &__status {
    position: absolute;
    width: 1px;
    height: 1px;
    padding: 0;
    margin: -1px;
    overflow: hidden;
    clip-path: inset(50%);
    white-space: nowrap;
    border: 0;
  }
}

@media (prefers-reduced-motion: reduce) {
  .lx-button__progress {
    display: none;
    animation: none;
  }

  .lx-button.is-loading :slotted(*) {
    opacity: 1;
  }
}

@media (hover: hover) and (pointer: fine) {
  .lx-button:hover:not(:disabled) {
    background: var(--c-hover);
    border-color: var(--c-line-strong);
  }

  .lx-button--primary:hover:not(:disabled) {
    background: var(--c-primary-hover);
    border-color: var(--c-primary-hover);
  }

  .lx-button--secondary:hover:not(:disabled) {
    border-color: var(--c-ink-400);
    background: var(--c-hover);
  }

  .lx-button--ghost:hover:not(:disabled) {
    background: var(--c-hover);
    border-color: transparent;
  }

  .lx-button--danger:hover:not(:disabled) {
    background: var(--c-danger-bg);
  }
}

@keyframes lx-button-spin {
  to {
    transform: rotate(360deg);
  }
}
</style>
