<script setup lang="ts">
import { computed, ref } from 'vue';

const props = withDefaults(
  defineProps<{
    type?: 'text' | 'password' | 'email' | 'number' | 'tel' | 'url' | 'datetime-local';
    placeholder?: string;
    disabled?: boolean;
    invalid?: boolean;
    clearable?: boolean;
    showPassword?: boolean;
  }>(),
  {
    type: 'text',
    placeholder: undefined,
    disabled: false,
    invalid: false,
    clearable: false,
    showPassword: false,
  },
);

const model = defineModel<string>({ default: '' });
const revealed = ref(false);
const input = ref<HTMLInputElement>();

defineOptions({ name: 'LxInput', inheritAttrs: false });

const inputType = computed(() => {
  if (props.type !== 'password' && !props.showPassword) return props.type;
  return revealed.value ? 'text' : 'password';
});

const canClear = computed(() => props.clearable && model.value.length > 0 && !props.disabled);

function clear() {
  model.value = '';
  input.value?.focus();
}

defineExpose({ focus: () => input.value?.focus() });
</script>

<template>
  <div class="lx-input" :class="{ 'is-invalid': invalid, 'is-disabled': disabled }">
    <input
      ref="input"
      v-bind="$attrs"
      class="lx-input__control"
      :type="inputType"
      :value="model"
      :placeholder="placeholder"
      :disabled="disabled"
      :aria-invalid="invalid || undefined"
      @input="model = ($event.target as HTMLInputElement).value"
    />
    <button
      v-if="canClear"
      type="button"
      class="lx-input__action"
      aria-label="清空输入"
      @click="clear"
    >
      ×
    </button>
    <button
      v-else-if="type === 'password' || showPassword"
      type="button"
      class="lx-input__action"
      :aria-label="revealed ? '隐藏密码' : '显示密码'"
      :aria-pressed="revealed"
      :disabled="disabled"
      @click="revealed = !revealed"
    >
      {{ revealed ? '隐藏' : '显示' }}
    </button>
  </div>
</template>

<style scoped lang="scss">
.lx-input {
  position: relative;
  display: block;
  width: 100%;
  min-width: 0;
}

.lx-input__control {
  width: 100%;
  height: var(--c-h-control);
  padding: 0 var(--c-s3);
  border: 1px solid var(--c-control-border);
  border-radius: var(--c-r-sm);
  outline: none;
  background: var(--c-paper);
  color: var(--c-ink-900);
  font-size: var(--c-text-lg);
  transition:
    border-color var(--c-dur-fast) var(--c-ease),
    box-shadow var(--c-dur-fast) var(--c-ease);

  &::placeholder {
    color: var(--c-ink-400);
  }

  &:focus {
    border-color: var(--c-brand-500);
    box-shadow: var(--c-focus-ring);
  }

  &:hover:not(:disabled):not(:focus) {
    border-color: var(--c-ink-400);
  }

  &:disabled {
    background: var(--c-sunken);
    color: var(--c-ink-400);
    cursor: not-allowed;
  }
}

.lx-input.is-invalid .lx-input__control {
  border-color: var(--c-danger-fg);
}

.lx-input__action {
  position: absolute;
  top: 50%;
  right: var(--c-s1);
  min-width: 32px;
  height: calc(var(--c-h-control) - var(--c-s2));
  padding: 0 var(--c-s1);
  border: 0;
  border-radius: var(--c-r-xs);
  background: transparent;
  color: var(--c-ink-500);
  font-size: var(--c-text-sm);
  cursor: pointer;
  transform: translateY(-50%);

  &:hover {
    background: var(--c-hover);
    color: var(--c-ink-700);
  }

  &:focus-visible {
    outline: 2px solid var(--c-brand-500);
    outline-offset: 0;
  }

  &:disabled {
    cursor: not-allowed;
    opacity: 0.5;
  }
}

.lx-input:has(.lx-input__action) .lx-input__control {
  padding-right: 56px;
}
</style>
