import { createPinia } from 'pinia';
import { enableAutoUnmount, flushPromises, mount } from '@vue/test-utils';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import {
  changeDictItemStatus,
  createDictItem,
  createDictType,
  getDictPage,
  getDictTypeTree,
  importDictCsv,
} from '@/api/dict';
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

enableAutoUnmount(afterEach);

async function renderDict(
  tenantCode = 'platform',
  actingTenantCode: string | null = null,
  permissions = ['*'],
) {
  const pinia = createPinia();
  const auth = useAuthStore(pinia);
  auth.profile = {
    userId: '1',
    username: 'admin',
    tenantId: '1',
    tenantCode,
    isolation: 'ROW',
    permissions,
    roles: [],
    sessionVersion: 0,
  };
  auth.actingTenantCode = actingTenantCode;
  const wrapper = mount(DictView, {
    attachTo: document.body,
    global: { plugins: [pinia], directives: { perm: vPerm } },
  });
  await flushPromises();
  return wrapper;
}
function findButton(root: Element, name: string) {
  return [...root.querySelectorAll('button')].find((b) => b.textContent?.trim() === name);
}
function modal() {
  return document.body.querySelector<HTMLElement>('.lx-dialog')!;
}
function fill(input: HTMLInputElement, value: string) {
  input.value = value;
  input.dispatchEvent(new Event('input', { bubbles: true }));
}
async function press(root: Element, name: string) {
  const button = findButton(root, name);
  expect(button, name).toBeDefined();
  button!.click();
  await flushPromises();
}
describe('DictView', () => {
  beforeEach(() => {
    document.body.innerHTML = '';
    window.sessionStorage.clear();
    vi.resetAllMocks();
    vi.mocked(getDictTypeTree).mockResolvedValue([
      {
        id: '1',
        revision: 't1',
        typeCode: 'tenant_status',
        typeName: '租户状态',
        systemFlag: true,
        status: 'ACTIVE',
        itemCount: 1,
      },
      {
        id: '2',
        revision: 't2',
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
          revision: 'a',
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

  it('过滤类型后主视图指向可见类型，零匹配时不保留之前的列表和写入按钮', async () => {
    const view = await renderDict();
    vi.mocked(getDictPage).mockResolvedValueOnce({
      records: [
        {
          id: '21',
          typeCode: 'data_scope',
          label: '本人',
          value: 'SELF',
          sortNo: 1,
          status: 'ACTIVE',
          systemFlag: true,
          revision: 'b',
        },
      ],
      total: 1,
    });
    await view.get('input[aria-label="搜索字典类型"]').setValue('scope');
    await flushPromises();
    expect(view.text()).toContain('SELF');
    expect(view.text()).not.toContain('ACTIVE');
    await view.get('input[aria-label="搜索字典类型"]').setValue('xyz');
    await flushPromises();
    expect(view.text()).toContain('没有匹配的字典类型');
    expect(view.find('table').exists()).toBe(false);
    expect(findButton(view.element, '新建字典项')?.disabled ?? true).toBe(true);
  });

  it('类型树加载失败与空数据分开，重试后才可编辑', async () => {
    vi.mocked(getDictTypeTree).mockRejectedValueOnce(new Error('读取中断'));
    const view = await renderDict();
    expect(view.text()).not.toContain('还没有字典类型');
    expect(view.text()).toContain('字典类型加载失败');
    await press(view.element, '重新加载');
    expect(view.text()).toContain('ACTIVE');
  });

  it('失败查询隐藏上次的行和批量操作，重试不使用未提交的新输入', async () => {
    const view = await renderDict();
    await view.get('tbody input[type=checkbox]').setValue(true);
    vi.mocked(getDictPage).mockRejectedValueOnce(new Error('中断'));
    const input = view.get('input[aria-label="搜索字典项"]');
    await input.setValue('  启用  ');
    await press(view.element, '查询');
    expect(view.text()).toContain('字典项加载失败');
    expect(view.find('tbody').exists()).toBe(false);
    expect(findButton(view.element, '批量停用')).toBeUndefined();
    await input.setValue('其余条件');
    await press(view.element, '重新加载');
    expect(vi.mocked(getDictPage).mock.calls.at(-1)?.[0].filters).toMatchObject({
      typeCode: 'tenant_status',
      keyword: '启用',
    });
    expect(view.text()).toContain('ACTIVE');
  });

  it('查询和翻页会清空勾选，内置项不能批量删除，批量停用需再次确认', async () => {
    const view = await renderDict();
    await view.get('tbody input[type=checkbox]').setValue(true);
    expect(findButton(view.element, '批量删除')).toBeUndefined();
    expect(findButton(view.element, '批量启用')?.disabled ?? true).toBe(true);
    await press(view.element, '批量停用');
    expect(changeDictItemStatus).not.toHaveBeenCalled();
    expect(modal().textContent).toContain('ACTIVE');
    await press(modal(), '取消');
    await press(view.element, '查询');
    expect(findButton(view.element, '批量停用')).toBeUndefined();
    expect(view.get<HTMLInputElement>('tbody input[type=checkbox]').element.checked).toBe(false);
  });

  it.each([
    ['fixture', null],
    ['platform', 'fixture'],
  ])('企业或代入身份 %s 只能查询详情和导出', async (tenant, acting) => {
    const view = await renderDict(String(tenant), acting);
    expect(view.text()).toContain('ACTIVE');
    for (const action of ['新建类型', '新建字典项', '编辑类型', '导入 CSV', '编辑'])
      expect(findButton(view.element, action)).toBeUndefined();
    await press(view.element, '详情');
    expect(modal().textContent).toContain('tenant_status');
    expect(findButton(modal(), '保存')).toBeUndefined();
  });

  it('仅有查询权限时导出当前筛选不依赖勾选，没有写入操作', async () => {
    const view = await renderDict('platform', null, ['system:dict:list']);
    expect(findButton(view.element, '导出查询结果')).toBeDefined();
    await view.get('tbody input[type=checkbox]').setValue(true);
    for (const action of [
      '导入 CSV',
      '编辑类型',
      '新建类型',
      '新建字典项',
      '编辑',
      '批量启用',
      '批量停用',
      '批量删除',
    ])
      expect(findButton(view.element, action)).toBeUndefined();
  });

  it('写入成功后类型树读取失败仍关闭表单，重新加载不重复提交', async () => {
    const view = await renderDict();
    vi.mocked(getDictTypeTree).mockRejectedValueOnce(new Error('读取中断'));
    await press(view.element, '新建字典项');
    const inputs = modal().querySelectorAll('input');
    fill(inputs[1]!, '  新项目  ');
    fill(inputs[2]!, '  NEW  ');
    await press(modal(), '保存');
    expect(createDictItem).toHaveBeenCalledWith(
      expect.objectContaining({ label: '新项目', value: 'NEW', status: 'ACTIVE' }),
    );
    expect(document.body.querySelector('.lx-dialog')).toBeNull();
    expect(view.text()).toContain('字典类型加载失败');
    await press(view.element, '重新加载');
    expect(createDictItem).toHaveBeenCalledTimes(1);
  });

  it('创建类型时阻止非法编码并规范化首尾空白，成功后只刷新一次类型树', async () => {
    vi.mocked(createDictType).mockResolvedValue('8');
    const view = await renderDict();
    await press(view.element, '新建类型');
    const inputs = modal().querySelectorAll('input');
    fill(inputs[0]!, 'INVALID-code');
    fill(inputs[1]!, '  包装方式  ');
    await press(modal(), '保存');
    expect(createDictType).not.toHaveBeenCalled();
    expect(modal().textContent).toContain('小写字母');
    fill(inputs[0]!, '  parcel_box  ');
    await press(modal(), '保存');
    expect(createDictType).toHaveBeenCalledWith(
      expect.objectContaining({ typeCode: 'parcel_box', typeName: '包装方式' }),
    );
    expect(getDictTypeTree).toHaveBeenCalledTimes(2);
  });

  it('排序拒绝负数、小数、超出整数范围和科学计数法，保留原有表单', async () => {
    const view = await renderDict();
    await press(view.element, '新建字典项');
    const inputs = modal().querySelectorAll('input');
    fill(inputs[1]!, '有效标签');
    fill(inputs[2]!, 'OK');
    for (const value of ['-1', '1.2', '2147483648', '1e2', '']) {
      fill(inputs[3]!, value);
      await press(modal(), '保存');
      expect(createDictItem).not.toHaveBeenCalled();
      expect(modal().textContent).toContain('整数');
      expect(inputs[2]!.value).toEqual('OK');
    }
  });

  it('批量停用只提交当前类型可修改的行及其对应的已确认版本', async () => {
    const view = await renderDict();
    await view.get('tbody input[type=checkbox]').setValue(true);
    await press(view.element, '批量停用');
    expect(changeDictItemStatus).not.toHaveBeenCalled();
    await press(modal(), '确认停用');
    expect(changeDictItemStatus).toHaveBeenCalledWith(['10'], 'DISABLED', {
      typeCode: 'tenant_status',
      expectedRevisions: { '10': 'a' },
    });
    expect(view.text()).not.toContain('已选择');
  });

  it('不发送空文件或非 CSV 文件，换文件后不会显示上一份的错误，成功后禁止重复导入', async () => {
    const view = await renderDict();
    await press(view.element, '导入 CSV');
    const input = modal().querySelector<HTMLInputElement>('input[type=file]')!;
    async function select(file: File) {
      Object.defineProperty(input, 'files', { value: [file], configurable: true });
      input.dispatchEvent(new Event('change', { bubbles: true }));
      await flushPromises();
    }
    for (const file of [
      new File([], 'empty.csv'),
      new File(['a'], 'data.xls'),
      new File([new Uint8Array(1048577)], 'big.csv'),
    ]) {
      await select(file);
      expect(findButton(modal(), '开始导入')?.disabled).toBe(true);
    }
    vi.mocked(importDictCsv)
      .mockResolvedValueOnce({
        totalRows: 2,
        successCount: 0,
        updateCount: 0,
        failureCount: 1,
        errors: [{ rowNumber: 3, message: '编码重复' }],
      })
      .mockResolvedValueOnce({
        totalRows: 1,
        successCount: 1,
        updateCount: 0,
        failureCount: 0,
        errors: [],
      });
    await select(new File(['first'], 'first.csv'));
    await press(modal(), '开始导入');
    expect(modal().textContent).toContain('编码重复');
    expect(modal().textContent).toContain('未写入');
    const fixed = new File(['corrected'], 'corrected.csv');
    await select(fixed);
    expect(modal().textContent).not.toContain('编码重复');
    await press(modal(), '开始导入');
    expect(importDictCsv).toHaveBeenLastCalledWith(fixed, false, 'tenant_status');
    expect(findButton(modal(), '开始导入')?.disabled ?? true).toBe(true);
    expect(importDictCsv).toHaveBeenCalledTimes(2);
  });

  it('旧服务缺少版本信息时仍能看详情，但不会放大勾选导出范围或写入', async () => {
    vi.mocked(getDictTypeTree).mockResolvedValueOnce([
      {
        id: '1',
        typeCode: 'tenant_status',
        typeName: '租户状态',
        status: 'ACTIVE',
        systemFlag: true,
        itemCount: 1,
      },
    ]);
    const view = await renderDict();
    expect(view.text()).toContain('System');
    expect(findButton(view.element, '新建字典项')?.disabled ?? true).toBe(true);
    expect(findButton(view.element, '导入 CSV')?.disabled ?? true).toBe(true);
    expect(findButton(view.element, '详情')).toBeDefined();
    expect(view.find('tbody input[type=checkbox]').exists()).toBe(false);
  });

  it('较长类型资料可以展开，切换类型后恢复折叠', async () => {
    vi.mocked(getDictTypeTree).mockResolvedValueOnce(
      ['tenant_status', 'data_scope'].map((typeCode, i) => ({
        id: String(i + 1),
        typeCode,
        typeName: '详细类型信息'.repeat(15),
        description: '多行说明'.repeat(45),
        systemFlag: true,
        status: 'ACTIVE' as const,
        itemCount: 1,
        revision: 'd',
      })),
    );
    const view = await renderDict();
    await press(view.element, '展开资料');
    expect(findButton(view.element, '收起资料')?.getAttribute('aria-expanded')).toBe('true');
    await view.get('input[aria-label="搜索字典类型"]').setValue('scope');
    await flushPromises();
    expect(findButton(view.element, '展开资料')?.getAttribute('aria-expanded')).toBe('false');
  });

  it('导入面板显示当前选择的文件名并提供重新选择入口', async () => {
    const view = await renderDict();
    await press(view.element, '导入 CSV');
    const file = modal().querySelector<HTMLInputElement>('input[type=file]')!;
    Object.defineProperty(file, 'files', {
      value: [new File(['x'], '本次导入.csv')],
      configurable: true,
    });
    file.dispatchEvent(new Event('change', { bubbles: true }));
    await flushPromises();
    expect(modal().textContent).toContain('本次导入.csv');
    expect(findButton(modal(), '选择 CSV 文件')).toBeDefined();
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
