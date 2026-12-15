<script setup lang="ts">
import { ref } from 'vue';
import { RouterLink, useRoute } from 'vue-router';
import type { NavNode } from '@/types/navigation';

const props = withDefaults(
  defineProps<{
    items: NavNode[];
    depth?: number;
  }>(),
  { depth: 0 },
);

const route = useRoute();
const openKeys = ref(
  new Set(props.items.filter((item) => item.children?.length).map((item) => item.resourceCode)),
);

function toggle(item: NavNode) {
  if (openKeys.value.has(item.resourceCode)) openKeys.value.delete(item.resourceCode);
  else openKeys.value.add(item.resourceCode);
}

function isActive(item: NavNode) {
  return route.matched.some((record) => record.name === item.resourceCode);
}
</script>

<template>
  <nav class="sidebar-menu" :data-depth="depth" aria-label="主导航">
    <template v-for="item in items" :key="item.resourceCode">
      <div v-if="item.children?.length" class="sidebar-menu__group">
        <button
          type="button"
          class="sidebar-menu__trigger"
          :aria-expanded="openKeys.has(item.resourceCode)"
          @click="toggle(item)"
        >
          <span class="sidebar-menu__icon">{{ item.icon || '·' }}</span>
          <span class="sidebar-menu__label">{{ item.resourceName }}</span>
          <span
            class="sidebar-menu__chevron"
            :data-open="openKeys.has(item.resourceCode) || undefined"
            aria-hidden="true"
          />
        </button>
        <div v-show="openKeys.has(item.resourceCode)" class="sidebar-menu__children">
          <SidebarMenu :items="item.children" :depth="depth + 1" />
        </div>
      </div>
      <RouterLink
        v-else
        :to="item.routePath || '/404'"
        class="sidebar-menu__link"
        :class="{ 'is-active': isActive(item) }"
        :aria-current="isActive(item) ? 'page' : undefined"
      >
        <span class="sidebar-menu__icon">{{ item.icon || '·' }}</span>
        <span class="sidebar-menu__label">{{ item.resourceName }}</span>
      </RouterLink>
    </template>
  </nav>
</template>

<style scoped lang="scss">
.sidebar-menu {
  display: grid;
  gap: var(--c-s1);

  &__trigger,
  &__link {
    display: flex;
    width: 100%;
    min-height: var(--c-h-control);
    padding: 0 var(--c-s3);
    align-items: center;
    gap: var(--c-s2);
    border: 0;
    border-radius: var(--c-r-sm);
    background: transparent;
    color: var(--c-sidebar-text);
    font-size: var(--c-text-md);
    text-align: left;
    text-decoration: none;
    cursor: pointer;
  }

  &__trigger:hover,
  &__link:hover {
    background: var(--c-sidebar-hover);
    color: var(--c-sidebar-text-strong);
  }

  &__link.is-active {
    background: var(--c-sidebar-active);
    color: var(--c-sidebar-text-strong);
  }

  &__icon {
    display: grid;
    width: 20px;
    height: 20px;
    flex-shrink: 0;
    place-items: center;
    border: 1px solid var(--c-sidebar-line);
    border-radius: var(--c-r-xs);
    font-size: var(--c-text-xs);
  }

  &__label {
    overflow: hidden;
    flex: 1;
    text-overflow: ellipsis;
    white-space: nowrap;
  }

  &__chevron {
    width: 6px;
    height: 6px;
    border-right: 1.5px solid currentColor;
    border-bottom: 1.5px solid currentColor;
    transform: rotate(45deg);
    transition: transform var(--c-dur-fast) var(--c-ease);

    &[data-open] {
      transform: rotate(225deg);
    }
  }

  &__children {
    display: grid;
    margin-left: var(--c-s3);
    padding-left: var(--c-s2);
    gap: var(--c-s1);
    border-left: 1px solid var(--c-sidebar-line);
  }
}
</style>
