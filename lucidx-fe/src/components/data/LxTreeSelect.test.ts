import { mount } from '@vue/test-utils';
import { describe, expect, it } from 'vitest';
import LxTreeSelect from './LxTreeSelect.vue';

describe('LxTreeSelect', () => {
  it('emits the selected node ids', async () => {
    const wrapper = mount(LxTreeSelect, {
      props: {
        modelValue: ['1'],
        items: [{ id: '1', label: '系统管理', children: [{ id: '2', label: '租户管理' }] }],
      },
    });

    await wrapper.findAll('input[type="checkbox"]')[1]?.setValue(true);
    expect(wrapper.emitted('update:modelValue')?.at(-1)).toEqual([['1', '2']]);
  });
});
