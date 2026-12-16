<script setup lang="ts">
import { computed } from 'vue';
import {
  PACKAGE_RESOURCE_TYPE_LABELS,
  type PackagePreviewNode,
} from '@/views/system/package/packageTree';

defineOptions({ name: 'PackagePreviewTree' });

const props = withDefaults(
  defineProps<{
    nodes: PackagePreviewNode[];
    expandedIds?: string[];
    depth?: number;
  }>(),
  { expandedIds: () => [], depth: 0 },
);

const emit = defineEmits<{ 'toggle-expand': [id: string] }>();

const expanded = computed(() => new Set(props.expandedIds));

const totalsById = computed(() => {
  const map = new Map<string, number>();
  const walk = (node: PackagePreviewNode): number => {
    let total = 1;
    for (const child of node.children ?? []) total += walk(child);
    map.set(node.id, total);
    return total;
  };
  for (const node of props.nodes) walk(node);
  return map;
});

function isGranularNode(node: PackagePreviewNode) {
  return node.resourceType === 'BUTTON' || node.resourceType === 'API';
}

function totalText(node: PackagePreviewNode) {
  return `${totalsById.value.get(node.id) ?? 1} 项`;
}
</script>

<template>
  <ul class="preview-tree" role="tree" :aria-label="depth === 0 ? '套餐资源预览' : undefined">
    <li v-for="node in nodes" :key="node.id" role="treeitem">
      <div class="preview-tree__row" :style="{ paddingLeft: `${depth * 18}px` }">
        <button
          v-if="node.children?.length"
          type="button"
          class="preview-tree__toggle"
          :aria-label="`${expanded.has(node.id) ? '收起' : '展开'} ${node.label}`"
          :aria-expanded="expanded.has(node.id)"
          @click="emit('toggle-expand', node.id)"
        >
          {{ expanded.has(node.id) ? '▾' : '▸' }}
        </button>
        <span v-else class="preview-tree__spacer" aria-hidden="true" />
        <span class="preview-tree__name">{{ node.label }}</span>
        <em
          v-if="isGranularNode(node) && node.resourceType"
          class="preview-tree__type"
          :class="`is-${node.resourceType.toLowerCase()}`"
        >
          {{ PACKAGE_RESOURCE_TYPE_LABELS[node.resourceType] }}
        </em>
        <span v-if="node.children?.length" class="preview-tree__stat">{{ totalText(node) }}</span>
      </div>
      <PackagePreviewTree
        v-if="node.children?.length && expanded.has(node.id)"
        :nodes="node.children"
        :expanded-ids="expandedIds"
        :depth="depth + 1"
        @toggle-expand="emit('toggle-expand', $event)"
      />
    </li>
  </ul>
</template>

<style scoped lang="scss">
.preview-tree {
  display: grid;
  margin: 0;
  padding: 0;
  gap: 2px;
  color: var(--c-ink-700);
  font-size: var(--c-text-md);
  list-style: none;

  &__row {
    display: flex;
    min-height: 28px;
    padding-right: var(--c-s2);
    align-items: center;
    gap: var(--c-s1);
    border-radius: var(--c-r-sm);

    &:hover {
      background: var(--c-hover);
    }
  }

  &__toggle {
    display: grid;
    width: 22px;
    height: 22px;
    padding: 0;
    flex-shrink: 0;
    place-items: center;
    border: 0;
    border-radius: var(--c-r-sm);
    background: transparent;
    color: var(--c-ink-500);
    font-size: 13px;
    line-height: 1;
    cursor: pointer;

    &:focus-visible {
      outline: 2px solid var(--c-brand-500);
      outline-offset: 1px;
    }
  }

  &__spacer {
    width: 22px;
    flex-shrink: 0;
  }

  &__name {
    overflow: hidden;
    text-overflow: ellipsis;
    white-space: nowrap;
  }

  &__type {
    display: inline-flex;
    height: 18px;
    padding: 0 5px;
    flex-shrink: 0;
    align-items: center;
    border-radius: 3px;
    background: var(--c-sunken);
    color: var(--c-ink-500);
    font-size: 10px;
    font-style: normal;
    line-height: 1;

    &.is-api {
      background: var(--c-info-bg);
      color: var(--c-info-fg);
    }
  }

  &__stat {
    flex-shrink: 0;
    color: var(--c-ink-400);
    font-size: 11px;
    font-variant-numeric: tabular-nums;
  }
}
</style>
