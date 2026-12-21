import { ref } from 'vue';

export function useExtensionAction() {
  const busy = ref(false);
  const error = ref('');

  async function run(operation: () => Promise<void>) {
    if (busy.value) {
      return;
    }

    error.value = '';
    busy.value = true;
    try {
      await operation();
    } catch (cause) {
      error.value = cause instanceof Error ? cause.message : '操作失败，请重试';
    } finally {
      busy.value = false;
    }
  }

  return { busy, error, run };
}

export function moveItem<T>(items: T[], index: number, offset: 1 | -1) {
  const target = index + offset;
  if (target < 0 || target >= items.length || index < 0 || index >= items.length) {
    return;
  }

  const moved = items.splice(index, 1);
  items.splice(target, 0, ...moved);
}
