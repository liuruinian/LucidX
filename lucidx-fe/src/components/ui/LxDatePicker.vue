<script setup lang="ts">
import { computed, ref } from 'vue';

const props = withDefaults(
  defineProps<{
    placeholder?: string;
    disabled?: boolean;
    min?: string;
    max?: string;
    clearable?: boolean;
  }>(),
  {
    placeholder: undefined,
    disabled: false,
    min: undefined,
    max: undefined,
    clearable: false,
  },
);

const model = defineModel<string>({ default: '' });
const input = ref<HTMLInputElement>();
const canClear = computed(() => props.clearable && model.value.length > 0 && !props.disabled);

defineOptions({ name: 'LxDatePicker', inheritAttrs: false });

function update(event: Event) {
  model.value = (event.target as HTMLInputElement).value;
}

function clear() {
  model.value = '';
  input.value?.focus();
}

defineExpose({ focus: () => input.value?.focus() });
</script>

<template>
  <div class="lx-date-picker">
    <input
      ref="input"
      v-bind="$attrs"
      class="lx-input__control"
      type="date"
      :value="model"
      :placeholder="placeholder"
      :disabled="disabled"
      :min="min"
      :max="max"
      @input="update"
    />
    <button
      v-if="canClear"
      type="button"
      class="lx-date-picker__clear"
      aria-label="清空日期"
      @click="clear"
    >
      ×
    </button>
  </div>
</template>

<style scoped lang="scss">
.lx-date-picker {
  position: relative;
  width: 100%;
}

.lx-date-picker__clear {
  position: absolute;
  top: 50%;
  right: var(--c-s2);
  width: 24px;
  height: 24px;
  padding: 0;
  border: 0;
  border-radius: var(--c-r-pill);
  background: var(--c-hover);
  color: var(--c-ink-600);
  line-height: 1;
  cursor: pointer;
  transform: translateY(-50%);
}

.lx-date-picker:has(.lx-date-picker__clear) .lx-input__control {
  padding-right: var(--c-s10);
}
</style>
