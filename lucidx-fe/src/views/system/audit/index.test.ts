import { createPinia } from 'pinia';
import { enableAutoUnmount, flushPromises, mount } from '@vue/test-utils';
import { afterEach, beforeAll, beforeEach, describe, expect, it, vi } from 'vitest';
import { exportAudits, getAuditPage } from '@/api/audit';
import { vPerm } from '@/directives/permission';
import { useAuthStore } from '@/stores/auth';
import type { AuditRecord } from '@/types/audit';
import AuditView from './index.vue';

vi.mock('@/api/audit', () => ({
  exportAudits: vi.fn(),
  getAuditPage: vi.fn(),
}));

enableAutoUnmount(afterEach);

beforeAll(() => {
  vi.stubGlobal(
    'ResizeObserver',
    vi.fn(() => ({ observe: vi.fn(), unobserve: vi.fn(), disconnect: vi.fn() })),
  );
  Element.prototype.scrollIntoView = vi.fn();
  URL.createObjectURL = vi.fn(() => 'blob:audit');
  URL.revokeObjectURL = vi.fn();
  HTMLAnchorElement.prototype.click = vi.fn();
});

function record(): AuditRecord {
  return {
    eventId: '0b6f2a8e-8d3d-4c5f-9f6e-6f4b3f4cfa11',
    source: 'SYSTEM',
    tenantId: 8,
    actorKind: 'USER',
    actorId: '1001',
    actingBy: '2002',
    operation: 'system:user:create',
    targetType: 'USER',
    targetId: '3100',
    outcome: 'FAILURE',
    occurredAt: '2026-12-18T10:00:00Z',
    receivedAt: '2026-12-18T10:00:02Z',
    traceId: '4bf92f3577b34da6a3ce929d0e0e4736',
    metadata: {
      errorType: 'ServiceException',
      durationMs: '12',
      reasonCode: 'DUPLICATE',
    },
  };
}

function setupPinia() {
  const pinia = createPinia();
  const auth = useAuthStore(pinia);
  auth.profile = {
    userId: '1',
    username: 'admin',
    tenantId: '1',
    tenantCode: 'platform',
    isolation: 'ROW',
    permissions: ['*'],
    roles: ['ROLE_ADMIN'],
    sessionVersion: 0,
  };
  return pinia;
}

function mountView() {
  return mount(AuditView, {
    attachTo: document.body,
    global: { plugins: [setupPinia()], directives: { perm: vPerm } },
  });
}

async function setInput(wrapper: ReturnType<typeof mountView>, label: string, value: string) {
  const input = wrapper.get(`input[aria-label="${label}"]`);
  await input.setValue(value);
}

describe('AuditView', () => {
  beforeEach(() => {
    document.body.innerHTML = '';
    vi.clearAllMocks();
    vi.mocked(getAuditPage).mockResolvedValue({
      records: [record()],
      nextCursor: null,
    });
    vi.mocked(exportAudits).mockResolvedValue(new Blob(['eventId\n'], { type: 'text/csv' }));
  });

  it('loads records and shows full detail with safe metadata', async () => {
    const wrapper = mountView();
    await flushPromises();

    expect(getAuditPage).toHaveBeenCalledWith({ pageNum: 1, pageSize: 10 });
    expect(wrapper.text()).toContain('system:user:create');
    expect(wrapper.text()).toContain('失败');
    expect(wrapper.text()).toContain('USER #3100');

    const detailButton = wrapper.findAll('button').find((button) => button.text() === '详情');
    await detailButton?.trigger('click');
    await flushPromises();

    const dialog = document.body.querySelector('.lx-dialog') as HTMLElement;
    expect(dialog.textContent).toContain(record().eventId);
    expect(dialog.textContent).toContain('用户 #1001');
    expect(dialog.textContent).toContain('用户 #2002');
    expect(dialog.textContent).toContain('ServiceException');
    expect(dialog.textContent).toContain('DUPLICATE');
  });

  it('applies validated filters and exports the applied filter set', async () => {
    const wrapper = mountView();
    await flushPromises();

    await setInput(wrapper, '租户 ID', ' 8 ');
    await setInput(wrapper, '操作标识', ' system:user:create ');

    const searchButton = wrapper.findAll('button').find((button) => button.text() === '查询');
    await searchButton?.trigger('click');
    await flushPromises();

    expect(getAuditPage).toHaveBeenLastCalledWith({
      pageNum: 1,
      pageSize: 10,
      tenantId: 8,
      operation: 'system:user:create',
    });

    await setInput(wrapper, '操作标识', 'system:role:update');
    const exportButton = wrapper.findAll('button').find((button) => button.text() === '导出审计');
    await exportButton?.trigger('click');
    await flushPromises();

    expect(exportAudits).toHaveBeenCalledWith({
      tenantId: 8,
      operation: 'system:user:create',
      pageNum: 1,
      pageSize: 200,
    });
    expect(URL.createObjectURL).toHaveBeenCalled();
  });

  it('moves by cursor and clears history when filters change', async () => {
    const next = record().eventId;
    vi.mocked(getAuditPage).mockResolvedValueOnce({ records: [record()], nextCursor: next });
    const wrapper = mountView();
    await flushPromises();
    const forward = wrapper.get('button[aria-label="下一页"]');

    await forward.trigger('click');
    await flushPromises();

    expect(getAuditPage).toHaveBeenLastCalledWith({ pageNum: 2, pageSize: 10, cursor: next });
    expect(wrapper.text()).toContain('第 2 页');
    expect(forward.attributes('disabled')).toBeDefined();
    await wrapper.get('button[aria-label="上一页"]').trigger('click');
    await flushPromises();
    expect(getAuditPage).toHaveBeenLastCalledWith({ pageNum: 1, pageSize: 10 });

    await setInput(wrapper, '操作标识', 'bff:logout');
    await wrapper
      .findAll('button')
      .find((button) => button.text() === '查询')
      ?.trigger('click');
    await flushPromises();
    expect(getAuditPage).toHaveBeenLastCalledWith({
      pageNum: 1,
      pageSize: 10,
      operation: 'bff:logout',
    });
    expect(wrapper.get('button[aria-label="上一页"]').attributes('disabled')).toBeDefined();
  });

  it('keeps the last successful page after a failed navigation', async () => {
    const cursor = record().eventId;
    vi.mocked(getAuditPage)
      .mockResolvedValueOnce({ records: [record()], nextCursor: cursor })
      .mockRejectedValueOnce(new Error('游标已过期'));
    const wrapper = mountView();
    await flushPromises();

    await wrapper.get('button[aria-label="下一页"]').trigger('click');
    await flushPromises();

    expect(wrapper.text()).toContain('游标已过期');
    expect(wrapper.text()).toContain('第 1 页');
    expect(wrapper.text()).toContain('system:user:create');
    await wrapper
      .findAll('button')
      .find((button) => button.text() === '重新加载')
      ?.trigger('click');
    await flushPromises();
    expect(getAuditPage).toHaveBeenLastCalledWith({ pageNum: 1, pageSize: 10 });
  });

  it('rejects invalid filter values before requesting the audit page', async () => {
    const wrapper = mountView();
    await flushPromises();
    vi.mocked(getAuditPage).mockClear();

    await setInput(wrapper, '租户 ID', '0');
    const searchButton = wrapper.findAll('button').find((button) => button.text() === '查询');
    await searchButton?.trigger('click');
    await flushPromises();

    expect(getAuditPage).not.toHaveBeenCalled();
    expect(wrapper.text()).toContain('租户 ID 必须是正整数');
  });

  it('distinguishes a filtered empty result from an empty audit log', async () => {
    const wrapper = mountView();
    await flushPromises();
    vi.mocked(getAuditPage).mockResolvedValueOnce({ records: [], nextCursor: null });

    await setInput(wrapper, '操作标识', 'system:role:update');
    await wrapper
      .findAll('button')
      .find((button) => button.text() === '查询')
      ?.trigger('click');
    await flushPromises();

    expect(wrapper.text()).toContain('没有匹配的审计记录');
  });

  it('resets filters and shows export errors returned by the server', async () => {
    vi.mocked(exportAudits).mockRejectedValue(new Error('审计导出最多 1000 条，请缩小筛选范围'));
    const wrapper = mountView();
    await flushPromises();

    await setInput(wrapper, '租户 ID', '8');
    const searchButton = wrapper.findAll('button').find((button) => button.text() === '查询');
    await searchButton?.trigger('click');
    await flushPromises();

    const resetButton = wrapper.findAll('button').find((button) => button.text() === '重置');
    await resetButton?.trigger('click');
    await flushPromises();
    expect(wrapper.get('input[aria-label="租户 ID"]').element as HTMLInputElement).toHaveProperty(
      'value',
      '',
    );
    expect(getAuditPage).toHaveBeenLastCalledWith({ pageNum: 1, pageSize: 10 });

    const exportButton = wrapper.findAll('button').find((button) => button.text() === '导出审计');
    await exportButton?.trigger('click');
    await flushPromises();
    expect(wrapper.text()).toContain('审计导出最多 1000 条，请缩小筛选范围');
  });
});
