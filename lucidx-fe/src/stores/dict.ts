import { defineStore } from 'pinia';
import { ref } from 'vue';
import type { DictEntry } from '@/types/system';

const STORAGE_KEY = 'lucidx-dict-demo';

const DEFAULT_ENTRIES: DictEntry[] = [
  { id: '1', type: 'tenant_status', label: '启用', value: 'ACTIVE', sortNo: 1, status: 'ACTIVE' },
  { id: '2', type: 'tenant_status', label: '停用', value: 'DISABLED', sortNo: 2, status: 'ACTIVE' },
  { id: '3', type: 'data_scope', label: '本人', value: 'SELF', sortNo: 1, status: 'ACTIVE' },
  { id: '4', type: 'data_scope', label: '全部', value: 'ALL', sortNo: 2, status: 'ACTIVE' },
];

function readEntries(): DictEntry[] {
  try {
    const raw = window.localStorage.getItem(STORAGE_KEY);
    if (!raw) return DEFAULT_ENTRIES.map((entry) => ({ ...entry }));
    const parsed = JSON.parse(raw) as unknown;
    return Array.isArray(parsed)
      ? (parsed as DictEntry[])
      : DEFAULT_ENTRIES.map((entry) => ({ ...entry }));
  } catch {
    return DEFAULT_ENTRIES.map((entry) => ({ ...entry }));
  }
}

function createId() {
  return (
    globalThis.crypto?.randomUUID?.() ?? `${Date.now()}-${Math.random().toString(16).slice(2)}`
  );
}

export const useDictStore = defineStore('dict', () => {
  const entries = ref<DictEntry[]>(readEntries());

  function persist() {
    try {
      window.localStorage.setItem(STORAGE_KEY, JSON.stringify(entries.value));
    } catch {
      // 本地演示存储不可用时保留内存状态。
    }
  }

  function create(input: Omit<DictEntry, 'id'>) {
    entries.value.push({ ...input, id: createId() });
    persist();
  }

  function update(entry: DictEntry) {
    entries.value = entries.value.map((item) => (item.id === entry.id ? { ...entry } : item));
    persist();
  }

  function remove(id: string) {
    entries.value = entries.value.filter((entry) => entry.id !== id);
    persist();
  }

  function resetDemo() {
    entries.value = DEFAULT_ENTRIES.map((entry) => ({ ...entry }));
    persist();
  }

  return { entries, create, update, remove, resetDemo };
});
