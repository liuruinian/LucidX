import { defineStore } from 'pinia';
import { ref } from 'vue';

const STORAGE_KEY = 'lucidx-workspace-shortcuts';
const MAX_PINNED = 6;
const MAX_RECENT = 6;

interface ShortcutState {
  pinned: string[];
  recent: string[];
}

function codes(value: unknown, limit: number): string[] {
  if (!Array.isArray(value)) return [];
  return [
    ...new Set(value.filter((item): item is string => typeof item === 'string' && item.length > 0)),
  ].slice(0, limit);
}

function readState(): ShortcutState {
  try {
    const raw = window.localStorage.getItem(STORAGE_KEY);
    if (!raw) return { pinned: [], recent: [] };
    const parsed = JSON.parse(raw) as Partial<ShortcutState>;
    return { pinned: codes(parsed.pinned, MAX_PINNED), recent: codes(parsed.recent, MAX_RECENT) };
  } catch {
    return { pinned: [], recent: [] };
  }
}

export const useWorkspaceStore = defineStore('workspace', () => {
  const stored = readState();
  const pinned = ref<string[]>(stored.pinned);
  const recent = ref<string[]>(stored.recent);

  function persist() {
    try {
      window.localStorage.setItem(
        STORAGE_KEY,
        JSON.stringify({ pinned: pinned.value, recent: recent.value }),
      );
    } catch {
      // 存储不可用时，当前页面仍保留内存中的快捷入口。
    }
  }

  function isPinned(resourceCode: string) {
    return pinned.value.includes(resourceCode);
  }

  function togglePin(resourceCode: string) {
    if (!resourceCode) return;
    pinned.value = isPinned(resourceCode)
      ? pinned.value.filter((code) => code !== resourceCode)
      : [...pinned.value, resourceCode].slice(-MAX_PINNED);
    persist();
  }

  function recordVisit(resourceCode: string) {
    if (!resourceCode) return;
    recent.value = [resourceCode, ...recent.value.filter((code) => code !== resourceCode)].slice(
      0,
      MAX_RECENT,
    );
    persist();
  }

  return { pinned, recent, isPinned, togglePin, recordVisit };
});
