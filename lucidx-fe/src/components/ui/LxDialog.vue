<script lang="ts" setup>
import {
  DialogContent,
  DialogDescription,
  DialogOverlay,
  DialogPortal,
  DialogRoot,
  DialogTitle,
} from 'reka-ui';

const props = withDefaults(
  defineProps<{
    title: string;
    description?: string;
    width?: string;
    placement?: 'center' | 'right';
    dismissible?: boolean;
    closeOnOutside?: boolean;
    modal?: boolean;
  }>(),
  {
    description: undefined,
    width: '520px',
    placement: 'center',
    dismissible: true,
    closeOnOutside: true,
    modal: true,
  },
);

const open = defineModel<boolean>('open', { default: false });

function guardDismiss(event: Event) {
  if (!props.dismissible) event.preventDefault();
}

function guardOutside(event: Event) {
  if (!props.dismissible || !props.closeOnOutside) event.preventDefault();
}

defineOptions({ name: 'LxDialog' });
</script>

<template>
  <DialogRoot v-model:open="open" :modal="modal">
    <DialogPortal>
      <DialogOverlay v-if="open && modal" class="lx-dialog__overlay" />
      <DialogContent
        v-if="open"
        :class="`lx-dialog--${props.placement}`"
        :style="{ width }"
        class="lx-dialog"
        @escape-key-down="guardDismiss"
        @interact-outside="guardOutside"
      >
        <header class="lx-dialog__header">
          <div>
            <DialogTitle class="lx-dialog__title">{{ title }}</DialogTitle>
            <DialogDescription
              :class="{ 'lx-dialog__description--hidden': !description }"
              class="lx-dialog__description"
            >
              {{ description || title }}
            </DialogDescription>
          </div>
          <button
            v-if="dismissible"
            aria-label="关闭窗口"
            class="lx-dialog__close"
            type="button"
            @click="open = false"
          >
            ×
          </button>
        </header>
        <div v-if="$slots.default" class="lx-dialog__body">
          <slot />
        </div>
        <footer v-if="$slots.footer" class="lx-dialog__footer">
          <slot name="footer" />
        </footer>
      </DialogContent>
    </DialogPortal>
  </DialogRoot>
</template>

<style lang="scss" scoped>
.lx-dialog__overlay {
  position: fixed;
  inset: 0;
  z-index: var(--c-z-modal);
  background: var(--c-scrim);
}

.lx-dialog {
  position: fixed;
  z-index: calc(var(--c-z-modal) + 1);
  top: 50%;
  left: 50%;
  display: flex;
  max-width: calc(100vw - var(--c-s8));
  max-height: calc(100dvh - var(--c-s12));
  flex-direction: column;
  overflow: hidden;
  border-radius: var(--c-r-lg);
  background: var(--c-paper);
  box-shadow: var(--c-e3);
  transform: translate(-50%, -50%);

  &--right {
    top: var(--c-s3);
    right: var(--c-s3);
    bottom: var(--c-s3);
    left: auto;
    height: calc(100dvh - var(--c-s6));
    max-height: none;
    border-radius: var(--c-r-lg);
    transform: none;
  }

  &__header {
    display: flex;
    padding: var(--c-s5) var(--c-s6);
    align-items: flex-start;
    justify-content: space-between;
    gap: var(--c-s4);

    > div {
      min-width: 0;
      overflow-wrap: anywhere;
    }
  }

  &__title {
    margin: 0;
    color: var(--c-ink-900);
    font-size: 18px;
    line-height: 1.3;
    font-weight: 600;
    letter-spacing: -0.02em;
  }

  &__description {
    max-height: 22dvh;
    margin: var(--c-s1) 0 0;
    overflow-y: auto;
    color: var(--c-ink-500);
    font-size: var(--c-text-sm);
  }

  &__description--hidden {
    position: absolute;
    width: 1px;
    height: 1px;
    padding: 0;
    overflow: hidden;
    clip: rect(0, 0, 0, 0);
    white-space: nowrap;
    border: 0;
  }

  &__close {
    display: grid;
    flex-shrink: 0;
    width: var(--c-h-control-sm);
    height: var(--c-h-control-sm);
    padding: 0;
    place-items: center;
    border: 0;
    border-radius: var(--c-r-sm);
    background: transparent;
    color: var(--c-ink-500);
    font-size: var(--c-text-xl);
    cursor: pointer;

    &:hover {
      background: var(--c-hover);
      color: var(--c-ink-900);
    }

    &:focus-visible {
      outline: 2px solid var(--c-brand-500);
      outline-offset: 2px;
    }
  }

  &__body {
    min-height: 0;
    padding: var(--c-s6);
    overflow-y: auto;
    border-top: 1px solid var(--c-line);
    color: var(--c-ink-700);
    overscroll-behavior: contain;
  }

  &__footer {
    display: flex;
    padding: var(--c-s4) var(--c-s6);
    justify-content: flex-end;
    gap: var(--c-s2);
    border-top: 1px solid var(--c-line);
    background: var(--c-sunken);
  }
}

@media (max-width: 767px) {
  .lx-dialog--right {
    inset: var(--c-s2);
    width: calc(100vw - var(--c-s4)) !important;
    height: auto;
  }
}
</style>
