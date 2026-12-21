import { createPinia } from 'pinia';
import { mount } from '@vue/test-utils';
import { createMemoryHistory, createRouter } from 'vue-router';
import { describe, expect, it } from 'vitest';
import App from './App.vue';

describe('App', () => {
  it('renders the active route through RouterView', async () => {
    const router = createRouter({
      history: createMemoryHistory(),
      routes: [
        {
          path: '/',
          name: 'test',
          component: { template: '<h1>Route Shell</h1>' },
        },
      ],
    });
    await router.push('/');
    await router.isReady();

    const wrapper = mount(App, {
      global: { plugins: [createPinia(), router] },
    });

    expect(wrapper.get('h1').text()).toBe('Route Shell');
    wrapper.unmount();
  });
});
