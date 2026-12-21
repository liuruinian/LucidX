import { defineStore } from 'pinia';
import { ref } from 'vue';

export type ThemeMode = 'light' | 'dark';

const STORAGE_KEY = 'lucidx-appearance-theme';

function readStoredTheme(): ThemeMode | null {
  try {
    const value = window.localStorage.getItem(STORAGE_KEY);
    return value === 'light' || value === 'dark' ? value : null;
  } catch {
    return null;
  }
}

function applyTheme(theme: ThemeMode) {
  document.documentElement.dataset.theme = theme;
}

export const useAppearanceStore = defineStore('appearance', () => {
  const theme = ref<ThemeMode>('light');

  function setTheme(value: ThemeMode) {
    theme.value = value;
    applyTheme(value);

    try {
      window.localStorage.setItem(STORAGE_KEY, value);
    } catch {
      // 隐私模式或存储不可用时，主题仍在当前页面生效。
    }
  }

  function toggleTheme() {
    setTheme(theme.value === 'light' ? 'dark' : 'light');
  }

  function initAppearance() {
    const storedTheme = readStoredTheme();
    if (storedTheme) {
      setTheme(storedTheme);
      return;
    }

    const prefersDark = window.matchMedia?.('(prefers-color-scheme: dark)').matches ?? false;
    setTheme(prefersDark ? 'dark' : 'light');
  }

  return { theme, setTheme, toggleTheme, initAppearance };
});
