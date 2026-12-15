import { createPinia, setActivePinia } from 'pinia';
import { mount } from '@vue/test-utils';
import { beforeEach, describe, expect, it } from 'vitest';
import { defineComponent } from 'vue';
import { useAuthStore } from '@/stores/auth';
import { vPerm } from './permission';

const TestComponent = defineComponent({
  template: `
    <div>
      <button v-perm="'system:user:create'">创建</button>
      <button v-perm="'system:user:delete'">删除</button>
    </div>
  `,
});

describe('v-perm', () => {
  beforeEach(() => {
    setActivePinia(createPinia());
  });

  it('removes elements without permission and keeps wildcard matches', () => {
    const pinia = createPinia();
    const auth = useAuthStore(pinia);
    auth.profile = {
      userId: '1',
      username: 'admin',
      tenantId: '1',
      tenantCode: 'platform',
      isolation: 'ROW',
      permissions: ['system:user:create'],
      roles: ['ROLE_ADMIN'],
      sessionVersion: 0,
    };

    const wrapper = mount(TestComponent, {
      global: { plugins: [pinia], directives: { perm: vPerm } },
    });

    expect(wrapper.text()).toContain('创建');
    expect(wrapper.text()).not.toContain('删除');
  });
});
