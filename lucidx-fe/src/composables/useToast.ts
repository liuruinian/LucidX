import { ref } from 'vue';

export interface ToastItem {
  id: number;
  message: string;
  type: 'info' | 'success' | 'warning' | 'error';
}

export interface ToastOptions {
  type?: ToastItem['type'];
  duration?: number;
}

export const toasts = ref<ToastItem[]>([]);
let sequence = 0;

export function toast(message: string, options: ToastOptions = {}) {
  const id = ++sequence;
  const item: ToastItem = {
    id,
    message,
    type: options.type ?? 'info',
  };
  toasts.value.push(item);
  window.setTimeout(() => dismissToast(id), options.duration ?? 3200);
  return id;
}

export function dismissToast(id: number) {
  toasts.value = toasts.value.filter((item) => item.id !== id);
}
