<script lang="ts" setup>
import LxIcon from '@/components/ui/LxIcon.vue';
import type { Resource } from '@/types/system';
import { ROLE_RESOURCE_TYPE_LABELS, type roleGrantStats } from '../roleTree';

defineOptions({ name: 'RoleResourceTree' });

const props = withDefaults(
  defineProps<{
    nodes: Resource[];
    selected: Set<string>;
    expanded: Set<string>;
    allowed: Set<string>;
    stats: ReturnType<typeof roleGrantStats>;
    linked: boolean;
    disabled: boolean;
    depth?: number;
  }>(),
  { depth: 0 },
);

const emit = defineEmits<{ toggle: [id: string]; 'toggle-expand': [id: string] }>();

function partial(id: string) {
  const stat = props.stats.get(id);
  return props.linked && !!stat && stat.selected > 0 && stat.selected < stat.total;
}
</script>

<template>
  <ul :aria-label="depth === 0 ? '角色资源树' : undefined" class="role-resource-tree">
    <li v-for="node in nodes" :key="node.id" class="role-resource-tree__node">
      <div :style="{ paddingLeft: Math.min(depth, 6) * 17 + 'px' }" class="role-resource-tree__row">
        <button
          v-if="node.children?.length"
          :aria-expanded="expanded.has(node.id)"
          :aria-label="(expanded.has(node.id) ? '收起 ' : '展开 ') + node.resourceName"
          class="role-resource-tree__toggle"
          type="button"
          @click="emit('toggle-expand', node.id)"
        >
          <LxIcon :name="expanded.has(node.id) ? 'chevronDown' : 'chevronRight'" :size="14" />
        </button>
        <span v-else aria-hidden="true" class="role-resource-tree__spacer" />
        <label class="role-resource-tree__label">
          <input
            :aria-label="node.resourceName + '（' + node.resourceCode + '）'"
            :checked="selected.has(node.id)"
            :indeterminate="partial(node.id)"
            :disabled="disabled || (!allowed.has(node.id) && !linked)"
            type="checkbox"
            @change="emit('toggle', node.id)"
          />
          <span class="role-resource-tree__name" :title="node.resourceName">{{
            node.resourceName
          }}</span>
          <span :class="{ 'is-api': node.resourceType === 'API' }" class="role-resource-tree__type">
            {{ ROLE_RESOURCE_TYPE_LABELS[node.resourceType] }}
          </span>
          <span v-if="node.status !== 'ACTIVE'" class="role-resource-tree__type">停用</span>
          <span v-if="!allowed.has(node.id)" class="role-resource-tree__type">路径</span>
          <span
            v-else-if="partial(node.id) && selected.has(node.id)"
            class="role-resource-tree__type"
            >本级已选</span
          >
          <span class="role-resource-tree__code" :title="node.resourceCode">{{
            node.resourceCode
          }}</span>
        </label>
        <span
          v-if="node.children?.length"
          class="role-resource-tree__stat"
          :class="{ 'is-active': stats.get(node.id)?.selected }"
        >
          {{ stats.get(node.id)?.selected }}/{{ stats.get(node.id)?.total }}
        </span>
      </div>
      <RoleResourceTree
        v-if="node.children?.length && expanded.has(node.id)"
        :depth="depth + 1"
        :expanded="expanded"
        :selected="selected"
        :allowed="allowed"
        :linked="linked"
        :disabled="disabled"
        :stats="stats"
        :nodes="node.children"
        @toggle="emit('toggle', $event)"
        @toggle-expand="emit('toggle-expand', $event)"
      />
    </li>
  </ul>
</template>

<style lang="scss" scoped>
.role-resource-tree {
  display: grid;
  min-width: 0;
  grid-template-columns: minmax(0, 1fr);
  margin: 0;
  padding: 0;
  gap: 2px;
  list-style: none;

  &__row {
    display: flex;
    min-height: 34px;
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
    color: var(--c-ink-900);
    font-size: var(--c-text-md);
    cursor: pointer;

    &:has(input:disabled) {
      cursor: default;
    }

    input {
      margin: 0;
      width: 15px;
      height: 15px;
      flex-shrink: 0;
      accent-color: var(--c-brand-600);
    }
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
    flex: 1;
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

@media (max-width: 660px) {
  .role-resource-tree__label {
    padding-block: var(--c-s1);
    gap: var(--c-s1);
    flex-wrap: wrap;
  }

  .role-resource-tree__name {
    white-space: normal;
    overflow-wrap: anywhere;
  }

  .role-resource-tree__code {
    flex-basis: 100%;
    padding-left: 19px;
    white-space: normal;
    overflow-wrap: anywhere;
  }
}
</style>
