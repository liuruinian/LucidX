<script lang="ts" setup>
import { computed } from 'vue';
import type { Resource } from '@/types/system';
import { PACKAGE_RESOURCE_TYPE_LABELS } from '../packageTree';

defineOptions({ name: 'PackageMenuTree' });

const props = withDefaults(
  defineProps<{
    nodes: Resource[];
    modelValue?: string[];
    expandedIds?: string[];
    depth?: number;
  }>(),
  { modelValue: () => [], expandedIds: () => [], depth: 0 },
);

const emit = defineEmits<{
  'update:modelValue': [value: string[]];
  toggle: [id: string];
  'toggle-expand': [id: string];
}>();

const selected = computed(() => new Set(props.modelValue));
const expanded = computed(() => new Set(props.expandedIds));

const statsById = computed(() => {
  const map = new Map<string, { selected: number; total: number }>();
  const walk = (node: Resource): { selected: number; total: number } => {
    const stat = {
      selected: selected.value.has(node.id) ? 1 : 0,
      total: 1,
    };
    for (const child of node.children ?? []) {
      const childStat = walk(child);
      stat.selected += childStat.selected;
      stat.total += childStat.total;
    }
    map.set(node.id, stat);
    return stat;
  };
  for (const node of props.nodes) walk(node);
  return map;
});

function isGranularNode(node: Resource) {
  return node.resourceType === 'BUTTON' || node.resourceType === 'API';
}

function statText(node: Resource) {
  const stat = statsById.value.get(node.id);
  if (!stat) return '';
  return stat.selected > 0 ? `${stat.selected}/${stat.total}` : `${stat.total} 项`;
}

function statActive(node: Resource) {
  return (statsById.value.get(node.id)?.selected ?? 0) > 0;
}
</script>

<template>
  <ul
    :aria-label="depth === 0 ? '产品包菜单列表' : undefined"
    class="package-menu-tree"
    role="tree"
  >
    <li v-for="node in nodes" :key="node.id" class="package-menu-tree__node" role="treeitem">
      <div :style="{ paddingLeft: `${depth * 18}px` }" class="package-menu-tree__row">
        <button
          v-if="node.children?.length"
          :aria-expanded="expanded.has(node.id)"
          :aria-label="`${expanded.has(node.id) ? '收起' : '展开'} ${node.resourceName}`"
          class="package-menu-tree__toggle"
          type="button"
          @click="emit('toggle-expand', node.id)"
        >
          {{ expanded.has(node.id) ? '▾' : '▸' }}
        </button>
        <span v-else aria-hidden="true" class="package-menu-tree__spacer" />
        <label class="package-menu-tree__label">
          <input
            :aria-label="`${node.resourceName}（${node.resourceCode}）`"
            :checked="selected.has(node.id)"
            type="checkbox"
            @change="emit('toggle', node.id)"
          />
          <span class="package-menu-tree__name">{{ node.resourceName }}</span>
          <span
            v-if="isGranularNode(node)"
            :class="`is-${node.resourceType.toLowerCase()}`"
            class="package-menu-tree__type"
            >{{ PACKAGE_RESOURCE_TYPE_LABELS[node.resourceType] }}</span
          >
          <span class="package-menu-tree__code">{{ node.resourceCode }}</span>
        </label>
        <span
          v-if="node.children?.length"
          :class="{ 'is-active': statActive(node) }"
          class="package-menu-tree__stat"
          >{{ statText(node) }}</span
        >
      </div>
      <PackageMenuTree
        v-if="node.children?.length && expanded.has(node.id)"
        :depth="depth + 1"
        :expanded-ids="expandedIds"
        :model-value="modelValue"
        :nodes="node.children"
        @toggle="emit('toggle', $event)"
        @toggle-expand="emit('toggle-expand', $event)"
        @update:model-value="emit('update:modelValue', $event)"
      />
    </li>
  </ul>
</template>

<style lang="scss" scoped>
.package-menu-tree {
  display: grid;
  margin: 0;
  padding: 0;
  gap: 2px;
  list-style: none;

  &__row {
    display: flex;
    min-height: 30px;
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

  &__label {
    display: flex;
    min-width: 0;
    flex: 1;
    align-items: center;
    gap: var(--c-s2);
    color: var(--c-ink-800);
    font-size: var(--c-text-md);
    cursor: pointer;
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
    line-height: 1;

    &.is-api {
      background: var(--c-info-bg);
      color: var(--c-info-fg);
    }
  }

  &__code {
    overflow: hidden;
    flex-shrink: 1;
    color: var(--c-ink-400);
    font-family: var(--c-font-mono);
    font-size: 11px;
    text-overflow: ellipsis;
    white-space: nowrap;
  }

  &__stat {
    flex-shrink: 0;
    color: var(--c-ink-400);
    font-size: 11px;
    font-variant-numeric: tabular-nums;

    &.is-active {
      color: var(--c-brand-600);
      font-weight: 500;
    }
  }
}
</style>
