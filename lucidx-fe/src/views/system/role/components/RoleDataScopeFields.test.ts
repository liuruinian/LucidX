import { enableAutoUnmount, flushPromises, mount } from '@vue/test-utils';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { getRoleScopeOptions } from '@/api/role';
import RoleDataScopeFields from './RoleDataScopeFields.vue';

vi.mock('@/api/role', () => ({ getRoleScopeOptions: vi.fn() }));
enableAutoUnmount(afterEach);
beforeEach(() => {
  vi.resetAllMocks();
  vi.mocked(getRoleScopeOptions).mockResolvedValue({
    organizations: [
      { id: '10', organizationCode: 'HQ', organizationName: '总部', status: 'ACTIVE', sortNo: 0 },
    ],
    departments: [
      {
        id: '11',
        organizationId: '10',
        parentId: '0',
        departmentCode: 'RD',
        departmentName: '研发',
        sortNo: 0,
        status: 'ACTIVE',
        children: [],
      },
      {
        id: '12',
        organizationId: '10',
        parentId: '11',
        departmentCode: 'QA',
        departmentName: '测试',
        sortNo: 0,
        status: 'ACTIVE',
        children: [],
      },
    ],
    posts: [],
  });
});
describe('角色自定义数据范围', () => {
  it('加载完成才允许提交并显示范围边界说明', async () => {
    const wrapper = mount(RoleDataScopeFields, { props: { organizations: [], departments: [] } });
    expect(wrapper.emitted('ready')).toEqual([[false]]);
    await flushPromises();
    expect(wrapper.emitted('ready')).toEqual([[false], [true]]);
    expect(wrapper.text()).toContain('空范围不会授予数据');
    expect(wrapper.text()).toContain('不自动选择子部门');
  });
  it('显式选择父部门不联动子部门或组织', async () => {
    const wrapper = mount(RoleDataScopeFields, { props: { organizations: [], departments: [] } });
    await flushPromises();
    await wrapper
      .findAll('label')
      .find((label) => label.text() === '研发')!
      .get('input')
      .setValue(true);
    expect(wrapper.emitted('update:departments')).toEqual([[['11']]]);
    expect(wrapper.emitted('update:organizations')).toBeUndefined();
  });
  it('目录加载失败不产生可提交状态，重试恢复', async () => {
    vi.mocked(getRoleScopeOptions).mockRejectedValueOnce(new Error('目录读取失败'));
    const wrapper = mount(RoleDataScopeFields, { props: { organizations: [], departments: [] } });
    await flushPromises();
    expect(wrapper.get('[role="alert"]').text()).toContain('目录读取失败');
    expect(wrapper.emitted('ready')).toEqual([[false]]);
    await wrapper.get('button').trigger('click');
    await flushPromises();
    expect(wrapper.emitted('ready')).toEqual([[false], [false], [true]]);
  });
  it('卸载后不应用迟到的目录请求', async () => {
    const data = await getRoleScopeOptions();
    let resolve!: (value: typeof data) => void;
    vi.mocked(getRoleScopeOptions).mockImplementationOnce(
      () =>
        new Promise((done) => {
          resolve = done;
        }),
    );
    const wrapper = mount(RoleDataScopeFields, { props: { organizations: [], departments: [] } });
    wrapper.unmount();
    resolve(data);
    await flushPromises();
    expect(wrapper.emitted('ready')).not.toContainEqual([true]);
  });
});
