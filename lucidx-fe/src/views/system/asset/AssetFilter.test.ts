import { mount } from '@vue/test-utils';
import { describe, expect, it } from 'vitest';
import AssetFilter from './AssetFilter.vue';

describe('AssetFilter', () => {
  it('hydrates the input from the applied URL filter and follows later updates', async () => {
    const wrapper = mount(AssetFilter, {
      props: { loading: false, code: 'A-1' },
    });
    const input = wrapper.get('input[aria-label="筛选资产编号"]');

    expect((input.element as HTMLInputElement).value).toBe('A-1');
    await wrapper.setProps({ code: 'B-2' });
    expect((input.element as HTMLInputElement).value).toBe('B-2');
  });
});
