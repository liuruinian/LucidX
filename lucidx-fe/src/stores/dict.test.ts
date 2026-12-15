import { createPinia, setActivePinia } from 'pinia';
import { beforeEach, describe, expect, it } from 'vitest';
import { useDictStore } from './dict';

describe('dict demo store', () => {
  beforeEach(() => {
    window.localStorage.clear();
    setActivePinia(createPinia());
  });

  it('creates, updates and removes entries with persistence', () => {
    const store = useDictStore();
    store.create({
      type: 'status',
      label: '启用',
      value: 'ACTIVE',
      sortNo: 1,
      status: 'ACTIVE',
    });
    const created = store.entries.at(-1);
    expect(created).toBeDefined();

    if (!created) return;
    store.update({ ...created, label: '已启用' });
    expect(store.entries.find((entry) => entry.id === created.id)?.label).toBe('已启用');
    expect(window.localStorage.getItem('lucidx-dict-demo')).toContain('已启用');

    store.remove(created.id);
    expect(store.entries.some((entry) => entry.id === created.id)).toBe(false);
  });
});
