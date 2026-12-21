<script lang="ts" setup>
import { ref } from 'vue';
import { RouterLink, useRoute } from 'vue-router';
import LxIcon from '@/components/ui/LxIcon.vue';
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
  <nav :data-depth="depth" aria-label="主导航" class="sidebar-menu">
    <template v-for="item in items" :key="item.resourceCode">
      <div v-if="item.children?.length" class="sidebar-menu__group">
        <button
          :aria-expanded="openKeys.has(item.resourceCode)"
          class="sidebar-menu__trigger"
          type="button"
          @click="toggle(item)"
        >
          <LxIcon :name="item.icon || 'grid'" :size="17" />
          <span class="sidebar-menu__label">{{ item.resourceName }}</span>
          <LxIcon
            :class="{ 'is-open': openKeys.has(item.resourceCode) }"
            :size="14"
            class="sidebar-menu__chevron"
            name="chevronDown"
          />
        </button>
        <div v-show="openKeys.has(item.resourceCode)" class="sidebar-menu__children">
          <SidebarMenu :depth="depth + 1" :items="item.children" />
        </div>
      </div>
      <RouterLink
        v-else
        :aria-current="isActive(item) ? 'page' : undefined"
        :class="{ 'is-active': isActive(item) }"
        :to="item.routePath || '/404'"
        class="sidebar-menu__link"
      >
        <LxIcon :name="item.icon || 'grid'" :size="17" />
        <span class="sidebar-menu__label">{{ item.resourceName }}</span>
      </RouterLink>
    </template>
  </nav>
</template>

<style lang="scss" scoped>
.sidebar-menu {
  display: grid;
  gap: 2px;

  &__trigger,
  &__link {
    display: flex;
    width: 100%;
    min-height: 36px;
    padding: 0 10px;
    align-items: center;
    gap: 10px;
    border: 0;
    border-radius: var(--c-r-sm);
    background: transparent;
    color: var(--c-sidebar-text);
    font-size: var(--c-text-lg);
    text-align: left;
    text-decoration: none;
    cursor: pointer;
    transition:
      background-color var(--c-dur-fast) var(--c-ease),
      color var(--c-dur-fast) var(--c-ease);
  }

  &__trigger:hover,
  &__link:hover {
    background: var(--c-sidebar-hover);
    color: var(--c-sidebar-text-strong);
  }

  &__link.is-active {
    background: var(--c-sidebar-active);
    color: var(--c-sidebar-text-strong);
    font-weight: 500;
  }

  &__label {
    overflow: hidden;
    flex: 1;
    text-overflow: ellipsis;
    white-space: nowrap;
  }

  &__chevron {
    color: var(--c-ink-400);
    transition: transform var(--c-dur-fast) var(--c-ease);

    &.is-open {
      transform: rotate(180deg);
    }
  }

  &__children {
    display: grid;
    margin: 2px 0 6px 18px;
    padding-left: var(--c-s2);
    gap: 2px;
    border-left: 1px solid var(--c-sidebar-line);
  }

  &[data-depth='1'] &__trigger,
  &[data-depth='1'] &__link {
    min-height: 32px;
    padding-left: var(--c-s2);
    font-size: var(--c-text-md);
  }
}
</style>
