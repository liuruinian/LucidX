import { createPinia, setActivePinia } from 'pinia';
import { beforeEach, describe, expect, it } from 'vitest';
import { useAppearanceStore } from './appearance';

describe('appearance store', () => {
  beforeEach(() => {
    window.localStorage.clear();
    document.documentElement.removeAttribute('data-theme');
  });

  it('applies and persists the selected theme', () => {
    setActivePinia(createPinia());
    const appearance = useAppearanceStore();

    appearance.setTheme('dark');

    expect(appearance.theme).toBe('dark');
    expect(document.documentElement.dataset.theme).toBe('dark');
    expect(window.localStorage.getItem('lucidx-appearance-theme')).toBe('dark');
  });

  it('restores the persisted theme on initialization', () => {
    window.localStorage.setItem('lucidx-appearance-theme', 'dark');
    setActivePinia(createPinia());
    const appearance = useAppearanceStore();

    appearance.initAppearance();

    expect(appearance.theme).toBe('dark');
    expect(document.documentElement.dataset.theme).toBe('dark');
  });
});
