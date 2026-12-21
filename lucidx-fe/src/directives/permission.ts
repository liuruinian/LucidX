import type { Directive } from 'vue';
import { useAuthStore } from '@/stores/auth';

function allowed(value: string | string[]) {
  const required = Array.isArray(value) ? value : [value];
  const authStore = useAuthStore();
  return required.some((permission) => authStore.hasPermission(permission));
}

export const vPerm: Directive<HTMLElement, string | string[]> = {
  mounted(element, binding) {
    if (!allowed(binding.value)) element.remove();
  },
  updated(element, binding) {
    if (!allowed(binding.value)) element.remove();
  },
};
