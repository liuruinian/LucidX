import { createPinia, setActivePinia } from 'pinia';
import { beforeEach, describe, expect, it } from 'vitest';
import { useWorkspaceStore } from './workspace';

describe('workspace shortcuts', () => {
  beforeEach(() => {
    window.localStorage.clear();
    setActivePinia(createPinia());
  });

  it('pins and unpins entries idempotently', () => {
    const store = useWorkspaceStore();

    store.togglePin('system:user:list');
    expect(store.pinned).toEqual(['system:user:list']);
    expect(store.isPinned('system:user:list')).toBe(true);

    store.togglePin('system:user:list');
    expect(store.pinned).toEqual([]);
    expect(store.isPinned('system:user:list')).toBe(false);
  });

  it('keeps recent visits unique, newest first and bounded', () => {
    const store = useWorkspaceStore();

    for (let index = 0; index < 10; index++) store.recordVisit(`menu:${index}`);
    store.recordVisit('menu:5');

    expect(store.recent).toHaveLength(6);
    expect(store.recent[0]).toBe('menu:5');
    expect(new Set(store.recent).size).toBe(store.recent.length);
  });

  it('restores valid persisted shortcuts and ignores malformed storage', () => {
    window.localStorage.setItem(
      'lucidx-workspace-shortcuts',
      JSON.stringify({ pinned: ['system:user:list'], recent: ['system:role:list'] }),
    );
    setActivePinia(createPinia());
    expect(useWorkspaceStore().pinned).toEqual(['system:user:list']);
    expect(useWorkspaceStore().recent).toEqual(['system:role:list']);

    window.localStorage.setItem('lucidx-workspace-shortcuts', '{broken');
    setActivePinia(createPinia());
    expect(useWorkspaceStore().pinned).toEqual([]);
    expect(useWorkspaceStore().recent).toEqual([]);
  });
});
