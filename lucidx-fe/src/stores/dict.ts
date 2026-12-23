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
  DictSelection,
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
  const typesFailed = ref(false);
  const cache = ref<Record<string, DictCacheEntry>>(readCache());
  const pending = new Map<string, Promise<DictItem[]>>();
  let treeRequest = 0;

  async function loadTypes(force = false) {
    if (typesLoaded.value && !force) return types.value;
    const request = ++treeRequest;
    typesFailed.value = false;
    try {
      const rows = await getDictTypeTree();
      if (request !== treeRequest) return types.value;
      if (!Array.isArray(rows)) throw new Error('字典类型列表不完整');
      types.value = rows;
      typesLoaded.value = true;
      return types.value;
    } catch (cause) {
      if (request !== treeRequest) return types.value;
      types.value = [];
      typesLoaded.value = false;
      typesFailed.value = true;
      throw cause;
    }
  }

  async function loadItems(typeCode: string, force = false) {
    const cached = cache.value[typeCode];
    if (!force && cached && Array.isArray(cached.data) && cached.expiresAt > Date.now())
      return cached.data.map((item) => ({ ...item }));
    const existing = pending.get(typeCode);
    if (!force && existing) return (await existing).map((item) => ({ ...item }));
    const request = getDictItems(typeCode);
    pending.set(typeCode, request);
    try {
      const data = await request;
      if (pending.get(typeCode) === request) {
        cache.value = {
          ...cache.value,
          [typeCode]: { data, expiresAt: Date.now() + CACHE_TTL },
        };
        persistCache(cache.value);
      }
      return data.map((item) => ({ ...item }));
    } finally {
      if (pending.get(typeCode) === request) pending.delete(typeCode);
    }
  }

  function invalidate(typeCode?: string) {
    if (typeCode) {
      pending.delete(typeCode);
      const next = { ...cache.value };
      delete next[typeCode];
      cache.value = next;
    } else {
      pending.clear();
      cache.value = {};
    }
    persistCache(cache.value);
  }

  async function refreshAfterWrite(typeCode?: string) {
    invalidate(typeCode);
    try {
      await loadTypes(true);
    } catch {
      // 写入已成功。页面通过 typesFailed 显示重新加载入口，不重放写请求。
      typesFailed.value = true;
    }
  }

  async function createType(input: DictTypeCreateInput) {
    const id = await createDictType(input);
    await refreshAfterWrite();
    return id;
  }

  async function updateType(input: DictTypeUpdateInput) {
    await updateDictType(input);
    await refreshAfterWrite();
  }

  async function removeType(id: string, revision?: string) {
    if (revision) await deleteDictType(id, revision);
    else await deleteDictType(id);
    await refreshAfterWrite();
  }

  async function createItem(input: DictItemCreateInput) {
    const id = await createDictItem(input);
    await refreshAfterWrite(input.typeCode);
    return id;
  }

  async function updateItem(input: DictItemUpdateInput, typeCode: string) {
    await updateDictItem(input);
    await refreshAfterWrite(typeCode);
  }

  async function removeItem(id: string, typeCode: string, revision?: string) {
    if (revision) await deleteDictItem(id, revision);
    else await deleteDictItem(id);
    await refreshAfterWrite(typeCode);
  }

  async function changeStatus(
    ids: string[],
    status: DictItem['status'],
    typeCode: string,
    selection?: DictSelection,
  ) {
    if (selection) await changeDictItemStatus(ids, status, selection);
    else await changeDictItemStatus(ids, status);
    await refreshAfterWrite(typeCode);
  }

  async function batchRemove(ids: string[], typeCode: string, selection?: DictSelection) {
    if (selection) await batchDeleteDictItems(ids, selection);
    else await batchDeleteDictItems(ids);
    await refreshAfterWrite(typeCode);
  }

  return {
    types,
    typesLoaded,
    typesFailed,
    refreshAfterWrite,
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
