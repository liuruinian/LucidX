<script setup lang="ts">
import LxIcon from '@/components/ui/LxIcon.vue';
import type { Resource } from '@/types/system';
import { PACKAGE_RESOURCE_TYPE_LABELS, type packageStats } from '../packageTree';

defineOptions({ name: 'PackageMenuTree' });
const props = withDefaults(
  defineProps<{
    nodes: Resource[];
    selected: Set<string>;
    allowed: Set<string>;
    expanded: Set<string>;
    matches: Set<string>;
    stats: ReturnType<typeof packageStats>;
    linked: boolean;
    readonly: boolean;
    depth?: number;
  }>(),
  { depth: 0 },
);
const emit = defineEmits<{ toggle: [id: string]; 'toggle-expand': [id: string] }>();
function partial(id: string) {
  const counts = props.stats.get(id);
  return props.linked && !!counts && counts.selected > 0 && counts.selected < counts.total;
}
</script>
<template>
  <ul class="package-menu-tree" :aria-label="depth === 0 ? '产品包资源树' : undefined">
    <li v-for="node of nodes" :key="node.id">
      <div class="node" :style="{ '--depth': Math.min(depth, 5) }">
        <button
          v-if="node.children?.length"
          class="expander"
          type="button"
          :aria-expanded="expanded.has(node.id)"
          :aria-label="(expanded.has(node.id) ? '收起 ' : '展开 ') + node.resourceName"
          @click="emit('toggle-expand', node.id)"
        >
          <LxIcon :name="expanded.has(node.id) ? 'chevronDown' : 'chevronRight'" :size="14" />
        </button>
        <span v-else class="space" aria-hidden="true" />
        <label :class="{ path: !matches.has(node.id) }">
          <input
            type="checkbox"
            :value="node.id"
            :aria-label="node.resourceName + '（' + node.resourceCode + '）'"
            :checked="selected.has(node.id)"
            :indeterminate="partial(node.id)"
            :disabled="
              readonly || !matches.has(node.id) || (!allowed.has(node.id) && !selected.has(node.id))
            "
            @change="emit('toggle', node.id)"
          />
          <span class="name">{{ node.resourceName }}</span>
          <span class="tag" :class="{ api: node.resourceType === 'API' }">{{
            PACKAGE_RESOURCE_TYPE_LABELS[node.resourceType]
          }}</span>
          <span v-if="!matches.has(node.id)" class="tag">路径</span>
          <span v-if="!allowed.has(node.id)" class="tag muted">{{
            node.status === 'ACTIVE' ? '上级停用' : '已停用'
          }}</span>
          <span v-if="partial(node.id) && selected.has(node.id)" class="tag selected"
            >本级已选</span
          >
          <code :title="node.resourceCode">{{ node.resourceCode }}</code>
        </label>
        <span
          v-if="(stats.get(node.id)?.total ?? 0) > 1"
          class="count"
          :class="{ used: (stats.get(node.id)?.selected ?? 0) > 0 }"
        >
          {{ stats.get(node.id)?.selected }}/{{ stats.get(node.id)?.total }}
        </span>
      </div>
      <PackageMenuTree
        v-if="node.children?.length && expanded.has(node.id)"
        :nodes="node.children"
        :depth="depth + 1"
        :selected="selected"
        :allowed="allowed"
        :expanded="expanded"
        :matches="matches"
        :linked="linked"
        :stats="stats"
        :readonly="readonly"
        @toggle="emit('toggle', $event)"
        @toggle-expand="emit('toggle-expand', $event)"
      />
    </li>
  </ul>
</template>
<style scoped lang="scss">
.package-menu-tree {
  display: grid;
  grid-template-columns: minmax(0, 1fr);
  gap: 2px;
  margin: 0;
  padding: 0;
  min-width: 0;
  list-style: none;
}
.node {
  display: flex;
  align-items: center;
  gap: var(--c-s1);
  min-height: 34px;
  padding: 2px var(--c-s2) 2px calc(var(--depth) * 17px);
  border-radius: var(--c-r-sm);
  &:hover {
    background: var(--c-hover);
  }
}
.space,
.expander {
  width: 23px;
  flex-shrink: 0;
}
.expander {
  display: grid;
  place-items: center;
  height: 26px;
  color: var(--c-ink-500);
  background: transparent;
  border: 0;
  border-radius: var(--c-r-sm);
  cursor: pointer;
  &:hover {
    background: var(--c-sunken);
  }
  &:focus-visible {
    outline: 2px solid var(--c-brand-500);
  }
}
label {
  min-width: 0;
  flex: 1;
  display: flex;
  align-items: center;
  gap: var(--c-s2);
  font-size: var(--c-text-md);
  cursor: pointer;
  color: var(--c-ink-900);
  &:has(input:disabled) {
    cursor: default;
  }
  &.path {
    color: var(--c-ink-500);
  }
  input {
    width: 15px;
    height: 15px;
    margin: 0;
    flex-shrink: 0;
    accent-color: var(--c-brand-600);
  }
}
.name {
  overflow-wrap: anywhere;
}
.tag {
  flex-shrink: 0;
  padding: 2px 5px;
  border-radius: var(--c-r-sm);
  font-size: var(--c-text-xs);
  background: var(--c-sunken);
  color: var(--c-ink-600);
  &.api,
  &.selected {
    background: var(--c-info-bg);
    color: var(--c-info-fg);
  }
  &.muted {
    background: var(--c-warning-bg);
    color: var(--c-warning-fg);
  }
}
code {
  flex: 1;
  min-width: 0;
  font-size: var(--c-text-sm);
  font-family: var(--c-font-mono);
  color: var(--c-ink-500);
  overflow-wrap: anywhere;
}
.count {
  font-size: var(--c-text-sm);
  color: var(--c-ink-500);
  font-variant-numeric: tabular-nums;
}
.used {
  color: var(--c-brand-700);
  font-weight: 600;
}
@media (max-width: 720px) {
  .node {
    padding: var(--c-s1) 0 var(--c-s1) calc(var(--depth) * 9px);
    align-items: flex-start;
  }
  .space,
  .expander {
    width: 18px;
    height: 22px;
  }
  label {
    gap: var(--c-s1);
    flex-wrap: wrap;
  }
  .name {
    max-width: calc(100% - 23px);
  }
  code {
    flex-basis: 100%;
    padding-left: 19px;
  }
  .count {
    padding-top: 3px;
  }
}
</style>
