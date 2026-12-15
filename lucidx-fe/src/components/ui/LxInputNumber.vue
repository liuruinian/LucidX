<script setup lang="ts">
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
    v-bind="$attrs"
    class="lx-input__control lx-input-number"
    type="number"
    :value="model"
    :min="min"
    :max="max"
    :step="step"
    :disabled="disabled"
    :placeholder="placeholder"
    @input="update"
    @change="normalize"
    @wheel="guardWheel"
  />
</template>

<style scoped lang="scss">
.lx-input-number {
  font-variant-numeric: tabular-nums;
}
</style>
