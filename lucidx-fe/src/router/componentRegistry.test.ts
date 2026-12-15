import { describe, expect, it } from 'vitest';
import RoutePlaceholder from '@/views/RoutePlaceholder.vue';
import { resolveRouteComponent } from './componentRegistry';

describe('componentRegistry', () => {
  it('resolves backend component paths to real view modules', () => {
    expect(resolveRouteComponent('system/tenant/index')).not.toBe(RoutePlaceholder);
    expect(resolveRouteComponent('/system/user/index.vue')).not.toBe(RoutePlaceholder);
  });

  it('falls back to the placeholder for unknown components', () => {
    expect(resolveRouteComponent('system/not-found/index')).toBe(RoutePlaceholder);
  });
});
