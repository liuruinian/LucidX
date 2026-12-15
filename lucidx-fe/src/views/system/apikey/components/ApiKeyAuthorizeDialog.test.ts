import { mount } from '@vue/test-utils';
import { describe, expect, it } from 'vitest';
import type { OpenApiRoute } from '@/types/apikey';
import ApiKeyAuthorizeDialog from './ApiKeyAuthorizeDialog.vue';

const routes: OpenApiRoute[] = [
  {
    id: '10',
    routeKey: 'user_page',
    routeName: '用户分页',
    module: 'system',
    httpMethod: 'GET',
    uri: '/system/user/page',
    hosts: [],
    upstreamNodes: [{ host: 'demo-app', port: 5678, weight: 1 }],
    aclEnabled: true,
    status: 'ACTIVE',
    syncStatus: 'SYNCED',
    version: '0',
  },
  {
    id: '11',
    routeKey: 'order_page',
    routeName: '订单分页',
    module: 'order',
    httpMethod: 'GET',
    uri: '/order/page',
    hosts: [],
    upstreamNodes: [{ host: 'demo-app', port: 5678, weight: 1 }],
    aclEnabled: true,
    status: 'ACTIVE',
    syncStatus: 'SYNCED',
    version: '0',
  },
];

describe('ApiKeyAuthorizeDialog', () => {
  it('loads authorized ids and emits selected route ids', async () => {
    const wrapper = mount(ApiKeyAuthorizeDialog, {
      props: {
        open: true,
        appKey: 'ak_demo',
        customerName: '客户 A',
        routes,
        authorizedIds: ['10'],
      },
      attachTo: document.body,
    });
    await wrapper.vm.$nextTick();

    expect(document.body.textContent).toContain('用户分页');
    expect(document.body.textContent).toContain('已选择 1 / 2 条路由');

    const selectAll = [...document.body.querySelectorAll('button')].find(
      (button) => button.textContent?.trim() === '全选',
    ) as HTMLButtonElement;
    selectAll.click();
    await wrapper.vm.$nextTick();

    const save = [...document.body.querySelectorAll('button')].find(
      (button) => button.textContent?.trim() === '保存授权',
    ) as HTMLButtonElement;
    save.click();

    expect(wrapper.emitted('save')?.at(-1)).toEqual([['10', '11']]);
    wrapper.unmount();
  });
});
