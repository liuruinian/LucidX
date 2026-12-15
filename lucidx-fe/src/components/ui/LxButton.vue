<script setup lang="ts">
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
    :type="type"
    class="lx-button"
    :class="[
      `lx-button--${variant}`,
      `lx-button--${size}`,
      { 'is-icon': iconOnly, 'is-block': block, 'is-loading': loading },
    ]"
    :data-variant="variant"
    :data-size="size"
    :disabled="disabled || loading"
    :aria-busy="loading || undefined"
  >
    <span v-if="loading" class="lx-button__progress" aria-hidden="true" />
    <slot />
  </button>
</template>

<style scoped lang="scss">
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
      visibility: hidden;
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
    background: var(--c-brand-600);
    border-color: var(--c-brand-600);
    color: var(--c-on-brand);
  }

  &--ghost {
    background: transparent;
    border-color: transparent;
    color: var(--c-ink-600);
  }

  &--danger {
    background: var(--c-danger-bg);
    border-color: color-mix(in srgb, var(--c-danger-fg) 18%, var(--c-danger-bg));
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
}

@media (hover: hover) and (pointer: fine) {
  .lx-button:hover:not(:disabled) {
    background: var(--c-hover);
    border-color: var(--c-line-strong);
  }

  .lx-button--primary:hover:not(:disabled) {
    background: var(--c-brand-700);
    border-color: var(--c-brand-700);
  }

  .lx-button--ghost:hover:not(:disabled) {
    background: var(--c-hover);
    border-color: transparent;
  }

  .lx-button--danger:hover:not(:disabled) {
    background: color-mix(in srgb, var(--c-danger-fg) 12%, var(--c-paper));
  }
}

@keyframes lx-button-spin {
  to {
    transform: rotate(360deg);
  }
}
</style>
