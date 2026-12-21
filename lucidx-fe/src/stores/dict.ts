import { defineStore } from 'pinia';
import { ref } from 'vue';
import {
  batchDeleteDictItems,
  changeDictItemStatus,
  createDictItem,
  createDictType,
  deleteDictItem,
  deleteDictType,
  getDictItems,
  getDictTypeTree,
  updateDictItem,
  updateDictType,
} from '@/api/dict';
import type {
  DictItem,
  DictItemCreateInput,
  DictItemUpdateInput,
  DictType,
  DictTypeCreateInput,
  DictTypeUpdateInput,
} from '@/types/system';

const CACHE_KEY = 'lucidx-dict-cache-v1';
const CACHE_TTL = 5 * 60 * 1000;

interface DictCacheEntry {
  data: DictItem[];
  expiresAt: number;
}

function readCache(): Record<string, DictCacheEntry> {
  try {
    const raw = window.sessionStorage.getItem(CACHE_KEY);
    if (!raw) return {};
    const parsed = JSON.parse(raw) as unknown;
    return parsed && typeof parsed === 'object' ? (parsed as Record<string, DictCacheEntry>) : {};
  } catch {
    return {};
  }
}

function persistCache(cache: Record<string, DictCacheEntry>) {
  try {
    window.sessionStorage.setItem(CACHE_KEY, JSON.stringify(cache));
  } catch {
    // 缓存不可用时保留内存状态，不阻断业务操作。
  }
}

export const useDictStore = defineStore('dict', () => {
  const types = ref<DictType[]>([]);
  const typesLoaded = ref(false);
  const cache = ref<Record<string, DictCacheEntry>>(readCache());

  async function loadTypes(force = false) {
    if (typesLoaded.value && !force) return types.value;
    types.value = await getDictTypeTree();
    typesLoaded.value = true;
    return types.value;
  }

  async function loadItems(typeCode: string, force = false) {
    const cached = cache.value[typeCode];
    if (!force && cached && cached.expiresAt > Date.now()) return cached.data;
    const data = await getDictItems(typeCode);
    cache.value = {
      ...cache.value,
      [typeCode]: { data, expiresAt: Date.now() + CACHE_TTL },
    };
    persistCache(cache.value);
    return data;
  }

  function invalidate(typeCode?: string) {
    if (typeCode) {
      const next = { ...cache.value };
      delete next[typeCode];
      cache.value = next;
    } else {
      cache.value = {};
    }
    persistCache(cache.value);
  }

  async function createType(input: DictTypeCreateInput) {
    const id = await createDictType(input);
    invalidate();
    await loadTypes(true);
    return id;
  }

  async function updateType(input: DictTypeUpdateInput) {
    await updateDictType(input);
    invalidate();
    await loadTypes(true);
  }

  async function removeType(id: string) {
    await deleteDictType(id);
    invalidate();
    await loadTypes(true);
  }

  async function createItem(input: DictItemCreateInput) {
    const id = await createDictItem(input);
    invalidate(input.typeCode);
    await loadTypes(true);
    return id;
  }

  async function updateItem(input: DictItemUpdateInput, typeCode: string) {
    await updateDictItem(input);
    invalidate(typeCode);
    await loadTypes(true);
  }

  async function removeItem(id: string, typeCode: string) {
    await deleteDictItem(id);
    invalidate(typeCode);
    await loadTypes(true);
  }

  async function changeStatus(ids: string[], status: DictItem['status'], typeCode: string) {
    await changeDictItemStatus(ids, status);
    invalidate(typeCode);
    await loadTypes(true);
  }

  async function batchRemove(ids: string[], typeCode: string) {
    await batchDeleteDictItems(ids);
    invalidate(typeCode);
    await loadTypes(true);
  }

  return {
    types,
    typesLoaded,
    loadTypes,
    loadItems,
    invalidate,
    createType,
    updateType,
    removeType,
    createItem,
    updateItem,
    removeItem,
    changeStatus,
    batchRemove,
  };
});
