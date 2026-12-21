<script lang="ts" setup>
import { ref } from 'vue';

const props = withDefaults(
  defineProps<{
    min?: number;
    max?: number;
    step?: number;
    disabled?: boolean;
    placeholder?: string;
  }>(),
  {
    min: undefined,
    max: undefined,
    step: 1,
    disabled: false,
    placeholder: undefined,
  },
);

const model = defineModel<number | null | undefined>();
const input = ref<HTMLInputElement>();

defineOptions({ name: 'LxInputNumber', inheritAttrs: false });

function update(event: Event) {
  const value = (event.target as HTMLInputElement).valueAsNumber;
  model.value = Number.isFinite(value) ? value : null;
}

function normalize(event: Event) {
  const target = event.target as HTMLInputElement;
  const value = target.valueAsNumber;

  if (!Number.isFinite(value)) {
    model.value = null;
    return;
  }

  const next = Math.min(props.max ?? Infinity, Math.max(props.min ?? -Infinity, value));
  model.value = next;
  target.value = String(next);
}

function guardWheel(event: WheelEvent) {
  if (document.activeElement === event.target) event.preventDefault();
}

defineExpose({ focus: () => input.value?.focus() });
</script>

<template>
  <input
    ref="input"
    :disabled="disabled"
    :max="max"
    :min="min"
    :placeholder="placeholder"
    :step="step"
    :value="model"
    class="lx-input__control lx-input-number"
    type="number"
    v-bind="$attrs"
    @change="normalize"
    @input="update"
    @wheel="guardWheel"
  />
</template>

<style lang="scss" scoped>
.lx-input-number {
  font-variant-numeric: tabular-nums;
}
</style>
