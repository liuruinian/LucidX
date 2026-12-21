import { mount } from '@vue/test-utils';
import { describe, expect, it } from 'vitest';
import LxSelect from '@/components/ui/LxSelect.vue';
import LxDataTable from './LxDataTable.vue';
import LxFilterBar from './LxFilterBar.vue';
import LxPagination from './LxPagination.vue';

const rows = [
  { id: '1', name: '租户 A' },
  { id: '2', name: '租户 B' },
];

const columns = [
  { id: 'name', header: '租户名称', key: 'name' as const, sortable: true },
  { id: 'id', header: '租户 ID', key: 'id' as const, mono: true },
];

describe('LxDataTable', () => {
  it('renders controlled rows and emits server-side sorting', async () => {
    const wrapper = mount(LxDataTable, {
      props: { rows, columns, rowKey: (row: (typeof rows)[number]) => row.id },
    });

    expect(wrapper.findAll('tbody tr')).toHaveLength(2);
    expect(wrapper.text()).toContain('租户 A');
    expect(wrapper.text()).toContain('租户 B');

    await wrapper.get('.lx-data-table__sort').trigger('click');
    expect(wrapper.emitted('sort-change')).toEqual([[[{ field: 'name', direction: 'asc' }]]]);
  });

  it('emits selected row ids and renders the empty state', async () => {
    const wrapper = mount(LxDataTable, {
      props: { rows, columns, rowKey: (row: (typeof rows)[number]) => row.id, selectable: true },
    });
    const checkboxes = wrapper.findAll('tbody input[type="checkbox"]');

    await checkboxes[0]?.setValue(true);
    expect(wrapper.emitted('selection-change')).toEqual([[['1']]]);

    await wrapper.setProps({ rows: [] });
    expect(wrapper.text()).toContain('没有匹配的记录');
  });
});

describe('LxPagination', () => {
  it('changes page and resets to page one when page size changes', async () => {
    const wrapper = mount(LxPagination, {
      props: { total: 95, page: 2, size: 10 },
    });

    expect(wrapper.text()).toContain('2 / 10');

    const largeTotal = mount(LxPagination, {
      props: { total: '9007199254740993', page: 1, size: 10 },
    });
    expect(largeTotal.text()).toContain('9007199254740993');
    largeTotal.unmount();

    await wrapper.get('[aria-label="下一页"]').trigger('click');
    expect(wrapper.emitted('change')).toEqual([[{ page: 3, size: 10 }]]);

    wrapper.findComponent(LxSelect).vm.$emit('update:modelValue', '20');
    await wrapper.vm.$nextTick();
    expect(wrapper.emitted('change')?.at(-1)).toEqual([{ page: 1, size: 20 }]);
  });
});

describe('LxFilterBar', () => {
  it('emits search on submit and reset on click', async () => {
    const wrapper = mount(LxFilterBar, {
      slots: { default: '<input aria-label="关键字" />' },
    });

    await wrapper.get('form').trigger('submit');
    expect(wrapper.emitted('search')).toHaveLength(1);

    const reset = wrapper.findAll('button').find((button) => button.text() === '重置');
    await reset?.trigger('click');
    expect(wrapper.emitted('reset')).toHaveLength(1);
  });
});
