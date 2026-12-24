import { nextTick } from 'vue';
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

  it('hydrates server sorting from restored URL state', async () => {
    const wrapper = mount(LxDataTable, {
      props: {
        rows,
        columns,
        rowKey: (row: (typeof rows)[number]) => row.id,
        sorts: [{ field: 'name', direction: 'desc' }],
      },
    });

    expect(wrapper.get('th[data-column="name"]').attributes('aria-sort')).toBe('descending');

    await wrapper.setProps({ sorts: [{ field: 'name', direction: 'asc' }] });
    expect(wrapper.get('th[data-column="name"]').attributes('aria-sort')).toBe('ascending');
  });

  it('maps display column ids to stable backend sort fields', async () => {
    const wrapper = mount(LxDataTable, {
      props: {
        rows,
        columns: [
          { id: 'displayName', header: '名称', key: 'name', sortable: true, sortField: 'name' },
        ],
        rowKey: (row: (typeof rows)[number]) => row.id,
        sorts: [{ field: 'name', direction: 'desc' }],
      },
    });

    expect(wrapper.get('th[data-column="displayName"]').attributes('aria-sort')).toBe('descending');
    await wrapper.get('.lx-data-table__sort').trigger('click');
    await wrapper.get('.lx-data-table__sort').trigger('click');
    expect(wrapper.emitted('sort-change')?.at(-1)).toEqual([[{ field: 'name', direction: 'asc' }]]);
  });

  it('emits selected row ids and renders the empty state', async () => {
    const wrapper = mount(LxDataTable, {
      props: { rows, columns, rowKey: (row: (typeof rows)[number]) => row.id, selectable: true },
    });
    const checkboxes = wrapper.findAll('tbody input[type="checkbox"]');

    await checkboxes[0]?.setValue(true);
    expect(wrapper.emitted('selection-change')).toEqual([[['1']]]);

    await wrapper.setProps({ rows: [] });
    expect(wrapper.text()).toContain('暂无数据');

    await wrapper.setProps({ filtered: true });
    expect(wrapper.text()).toContain('没有匹配的记录');
  });

  it('restores table scroll memory after rows are ready', async () => {
    window.sessionStorage.setItem('lucidx-table-scroll:users', '321');
    const wrapper = mount(LxDataTable, {
      props: {
        rows,
        columns,
        rowKey: (row: (typeof rows)[number]) => row.id,
        loading: true,
        scrollMemoryKey: 'users',
      },
    });
    const scroll = wrapper.get('.lx-data-table__scroll').element as HTMLElement;

    await wrapper.setProps({ loading: false });
    await nextTick();
    expect(scroll.scrollTop).toBe(321);

    scroll.scrollTop = 123;
    wrapper.unmount();
    expect(window.sessionStorage.getItem('lucidx-table-scroll:users')).toBe('123');
  });

  it('saves scroll memory before refresh or pagehide', () => {
    const wrapper = mount(LxDataTable, {
      props: {
        rows,
        columns,
        rowKey: (row: (typeof rows)[number]) => row.id,
        scrollMemoryKey: 'refresh-users',
      },
    });
    const scroll = wrapper.get('.lx-data-table__scroll').element as HTMLElement;

    scroll.scrollTop = 246;
    window.dispatchEvent(new Event('pagehide'));

    expect(window.sessionStorage.getItem('lucidx-table-scroll:refresh-users')).toBe('246');
  });

  it('does not reserve a fixed width for auto action columns', () => {
    const wrapper = mount(LxDataTable, {
      props: {
        rows,
        columns: [...columns, { id: 'actions', header: '操作', slot: 'actions', width: 'auto' }],
        rowKey: (row: (typeof rows)[number]) => row.id,
      },
    });

    expect(wrapper.get('th[data-column="actions"]').attributes('style')).toContain('width: auto');
    expect(wrapper.get('th[data-column="actions"]').attributes('style')).toContain(
      'min-width: max-content',
    );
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
