import { defineStore } from 'pinia';
import { ref } from 'vue';
import type { NavNode } from '@/types/navigation';

const STORAGE_KEY = 'lucidx-menu-cache';

interface MenuCache {
  navTree: NavNode[];
  loaded: boolean;
}

function readCache(): MenuCache {
  try {
    const raw = window.sessionStorage.getItem(STORAGE_KEY);
    if (!raw) return { navTree: [], loaded: false };
    const parsed = JSON.parse(raw) as Partial<MenuCache>;
    return {
      navTree: Array.isArray(parsed.navTree) ? parsed.navTree : [],
      loaded: parsed.loaded === true,
    };
  } catch {
    return { navTree: [], loaded: false };
  }
}

export const useMenuStore = defineStore('menu', () => {
  const cache = readCache();
  const navTree = ref<NavNode[]>(cache.navTree);
  const loaded = ref(cache.loaded);
  const registeredRouteNames = ref<string[]>([]);

  function set(tree: NavNode[]) {
    navTree.value = tree;
    loaded.value = true;
    registeredRouteNames.value = [];

    try {
      window.sessionStorage.setItem(STORAGE_KEY, JSON.stringify({ navTree: tree, loaded: true }));
    } catch {
      // 缓存不可用时，当前会话仍可使用内存中的导航树。
    }
  }

  function markRegistered(names: string[]) {
    registeredRouteNames.value = [...names];
  }

  function clear() {
    navTree.value = [];
    loaded.value = false;
    registeredRouteNames.value = [];

    try {
      window.sessionStorage.removeItem(STORAGE_KEY);
    } catch {
      // 忽略缓存清理失败，内存状态已经清空。
    }
  }

  return { navTree, loaded, registeredRouteNames, set, markRegistered, clear };
});
