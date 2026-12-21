import { mount } from '@vue/test-utils';
import { describe, expect, it } from 'vitest';
import LxEmptyState from './LxEmptyState.vue';
import LxPageHeader from './LxPageHeader.vue';

describe('LxPageHeader', () => {
  it('renders title, subtitle and action slot', () => {
    const wrapper = mount(LxPageHeader, {
      props: { title: '租户管理', subtitle: '维护平台租户与隔离配置' },
      slots: { actions: '<button>新建租户</button>' },
    });

    expect(wrapper.get('h1').text()).toBe('租户管理');
    expect(wrapper.text()).toContain('维护平台租户与隔离配置');
    expect(wrapper.text()).toContain('新建租户');
  });

  it('emits back without depending on the router', async () => {
    const wrapper = mount(LxPageHeader, {
      props: { title: '用户详情', showBack: true },
    });

    await wrapper.get('[aria-label="返回"]').trigger('click');
    expect(wrapper.emitted('back')).toHaveLength(1);
  });
});

describe('LxEmptyState', () => {
  it('renders error copy and emits retry', async () => {
    const wrapper = mount(LxEmptyState, { props: { mode: 'error' } });

    expect(wrapper.text()).toContain('加载失败');
    await wrapper.get('button').trigger('click');
    expect(wrapper.emitted('retry')).toHaveLength(1);
  });

  it('renders a custom empty action', async () => {
    const wrapper = mount(LxEmptyState, {
      props: {
        title: '还没有租户',
        description: '创建第一个租户开始使用。',
        actionText: '新建租户',
      },
    });

    expect(wrapper.text()).toContain('还没有租户');
    await wrapper.get('button').trigger('click');
    expect(wrapper.emitted('action')).toHaveLength(1);
  });
});
