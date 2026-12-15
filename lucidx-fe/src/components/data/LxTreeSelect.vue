<script setup lang="ts">
import { computed } from 'vue';

export interface LxTreeNode {
  id: string;
  label: string;
  disabled?: boolean;
  children?: LxTreeNode[];
}

const props = withDefaults(
  defineProps<{
    items: LxTreeNode[];
    modelValue?: string[];
  }>(),
  { modelValue: () => [] },
);

const emit = defineEmits<{ 'update:modelValue': [value: string[]] }>();

const selected = computed(() => new Set(props.modelValue));

function toggle(node: LxTreeNode) {
  if (node.disabled) return;
  const next = new Set(selected.value);
  if (next.has(node.id)) next.delete(node.id);
  else next.add(node.id);
  emit('update:modelValue', [...next]);
}

defineOptions({ name: 'LxTreeSelect' });
</script>

<template>
  <div class="lx-tree-select" role="tree" :aria-label="'树选择'">
    <template v-for="node in items" :key="node.id">
      <div
        class="lx-tree-select__node"
        role="treeitem"
        :aria-expanded="node.children?.length ? true : undefined"
      >
        <label :class="{ 'is-disabled': node.disabled }">
          <input
            type="checkbox"
            :checked="selected.has(node.id)"
            :disabled="node.disabled"
            @change="toggle(node)"
          />
          <span>{{ node.label }}</span>
        </label>
        <div v-if="node.children?.length" class="lx-tree-select__children" role="group">
          <LxTreeSelect
            :items="node.children"
            :model-value="modelValue"
            @update:model-value="emit('update:modelValue', $event)"
          />
        </div>
      </div>
    </template>
  </div>
</template>

<style scoped lang="scss">
.lx-tree-select {
  display: grid;
  gap: var(--c-s1);

  &__node {
    min-width: 0;
  }

  label {
    display: flex;
    min-height: var(--c-h-control-sm);
    padding: var(--c-s1) var(--c-s2);
    align-items: center;
    gap: var(--c-s2);
    border-radius: var(--c-r-sm);
    color: var(--c-ink-700);
    font-size: var(--c-text-md);
    cursor: pointer;

    &:hover {
      background: var(--c-hover);
    }

    &.is-disabled {
      color: var(--c-ink-400);
      cursor: not-allowed;
    }
  }

  &__children {
    display: grid;
    margin-left: var(--c-s5);
    padding-left: var(--c-s3);
    gap: var(--c-s1);
    border-left: 1px solid var(--c-line);
  }
}
</style>
