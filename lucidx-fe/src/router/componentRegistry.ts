import RoutePlaceholder from '@/views/RoutePlaceholder.vue';

const viewModules = import.meta.glob(['../views/**/*.vue', '!../views/RoutePlaceholder.vue']);

export function resolveRouteComponent(component?: string) {
  if (!component) return RoutePlaceholder;

  const normalized = component
    .replace(/\\/g, '/')
    .replace(/^\/+/, '')
    .replace(/^src\//, '')
    .replace(/^views\//, '')
    .replace(/\.vue$/, '');

  const candidates = [
    `../views/${normalized}.vue`,
    `../views/${normalized}/index.vue`,
    `../views/${normalized}`,
  ];

  return candidates.map((key) => viewModules[key]).find(Boolean) ?? RoutePlaceholder;
}
