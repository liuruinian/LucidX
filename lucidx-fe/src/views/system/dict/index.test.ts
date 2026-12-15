import { createPinia } from 'pinia';
import { flushPromises, mount } from '@vue/test-utils';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { createDictItem, getDictPage, getDictTypeTree } from '@/api/dict';
import { vPerm } from '@/directives/permission';
import { useAuthStore } from '@/stores/auth';
import DictView from './index.vue';

vi.mock('@/api/dict', () => ({
  batchDeleteDictItems: vi.fn(),
  changeDictItemStatus: vi.fn(),
  createDictItem: vi.fn(),
  createDictType: vi.fn(),
  deleteDictItem: vi.fn(),
  deleteDictType: vi.fn(),
  exportDictCsv: vi.fn(),
  getDictItems: vi.fn(),
  getDictPage: vi.fn(),
  getDictTypeTree: vi.fn(),
  importDictCsv: vi.fn(),
  updateDictItem: vi.fn(),
  updateDictType: vi.fn(),
}));

describe('DictView', () => {
  beforeEach(() => {
    window.sessionStorage.clear();
    vi.clearAllMocks();
    vi.mocked(getDictTypeTree).mockResolvedValue([
      {
        id: '1',
        typeCode: 'tenant_status',
        typeName: '租户状态',
        systemFlag: true,
        status: 'ACTIVE',
        itemCount: 1,
      },
      {
        id: '2',
        typeCode: 'data_scope',
        typeName: '数据范围',
        systemFlag: true,
        status: 'ACTIVE',
        itemCount: 1,
      },
    ]);
    vi.mocked(getDictPage).mockResolvedValue({
      records: [
        {
          id: '10',
          typeCode: 'tenant_status',
          label: '启用',
          value: 'ACTIVE',
          sortNo: 1,
          status: 'ACTIVE',
          systemFlag: true,
        },
      ],
      total: '1',
      pageNum: 1,
      pageSize: 10,
    });
    vi.mocked(createDictItem).mockResolvedValue('11');
  });

  it('renders the type tree and creates a dictionary item', async () => {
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

    const wrapper = mount(DictView, {
      attachTo: document.body,
      global: { plugins: [pinia], directives: { perm: vPerm } },
    });
    await flushPromises();

    expect(wrapper.text()).toContain('租户状态');
    expect(wrapper.text()).toContain('数据范围');
    expect(wrapper.text()).toContain('启用');

    const createButton = wrapper.findAll('button').find((button) => button.text() === '新建字典项');
    await createButton?.trigger('click');
    await flushPromises();

    const dialog = document.body.querySelector('.lx-dialog') as HTMLElement;
    const inputs = dialog.querySelectorAll('input');
    const labelInput = inputs[1] as HTMLInputElement;
    const valueInput = inputs[2] as HTMLInputElement;
    labelInput.value = '待处理';
    labelInput.dispatchEvent(new Event('input'));
    valueInput.value = 'PENDING';
    valueInput.dispatchEvent(new Event('input'));
    await flushPromises();

    const saveButton = [...dialog.querySelectorAll('button')].find(
      (button) => button.textContent?.trim() === '保存',
    ) as HTMLButtonElement;
    saveButton.click();
    await flushPromises();

    expect(createDictItem).toHaveBeenCalledWith(
      expect.objectContaining({ typeCode: 'tenant_status', label: '待处理', value: 'PENDING' }),
    );
    wrapper.unmount();
  });
});
