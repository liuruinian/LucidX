import { createPinia, setActivePinia } from 'pinia';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import {
  batchDeleteDictItems,
  changeDictItemStatus,
  createDictItem,
  createDictType,
  deleteDictItem,
  deleteDictType,
  getDictItems,
  getDictTypeTree,
  updateDictItem,
  updateDictType,
} from '@/api/dict';
import type { DictItem, DictType } from '@/types/system';
import { useDictStore } from './dict';

vi.mock('@/api/dict', () => ({
  batchDeleteDictItems: vi.fn(),
  changeDictItemStatus: vi.fn(),
  createDictItem: vi.fn(),
  createDictType: vi.fn(),
  deleteDictItem: vi.fn(),
  deleteDictType: vi.fn(),
  getDictItems: vi.fn(),
  getDictTypeTree: vi.fn(),
  updateDictItem: vi.fn(),
  updateDictType: vi.fn(),
}));

const types: DictType[] = [
  {
    id: '1',
    typeCode: 'tenant_status',
    typeName: '租户状态',
    systemFlag: true,
    status: 'ACTIVE',
    itemCount: 2,
  },
];

const items: DictItem[] = [
  {
    id: '10',
    typeCode: 'tenant_status',
    label: '启用',
    value: 'ACTIVE',
    sortNo: 1,
    status: 'ACTIVE',
    systemFlag: true,
  },
];

describe('dict store', () => {
  beforeEach(() => {
    window.sessionStorage.clear();
    setActivePinia(createPinia());
    vi.clearAllMocks();
    vi.mocked(getDictTypeTree).mockResolvedValue(types);
    vi.mocked(getDictItems).mockResolvedValue(items);
    vi.mocked(createDictType).mockResolvedValue('2');
    vi.mocked(createDictItem).mockResolvedValue('11');
  });

  afterEach(() => {
    vi.useRealTimers();
  });

  it('loads types and caches items for five minutes', async () => {
    vi.useFakeTimers();
    vi.setSystemTime(new Date('2026-12-15T10:00:00Z'));
    const store = useDictStore();

    await store.loadTypes();
    await store.loadItems('tenant_status');
    await store.loadItems('tenant_status');
    expect(getDictItems).toHaveBeenCalledTimes(1);

    vi.advanceTimersByTime(5 * 60 * 1000 + 1);
    await store.loadItems('tenant_status');
    expect(getDictItems).toHaveBeenCalledTimes(2);
  });

  it('invalidates a type cache after mutation', async () => {
    const store = useDictStore();
    await store.loadItems('tenant_status');
    store.invalidate('tenant_status');
    await store.loadItems('tenant_status');
    expect(getDictItems).toHaveBeenCalledTimes(2);
  });

  it('旧请求晚到不会覆盖写入后重新读取的选项，并发读取只发一次', async () => {
    const store = useDictStore();
    let finish!: (rows: DictItem[]) => void;
    vi.mocked(getDictItems).mockReturnValueOnce(
      new Promise((resolve) => {
        finish = resolve;
      }),
    );
    const old = store.loadItems('tenant_status');
    const concurrent = store.loadItems('tenant_status');
    expect(getDictItems).toHaveBeenCalledTimes(1);
    store.invalidate('tenant_status');
    const updated = [{ ...items[0]!, label: '现有选项' }];
    vi.mocked(getDictItems).mockResolvedValueOnce(updated);
    const visible = await store.loadItems('tenant_status');
    visible[0]!.label = '调用方修改';
    finish(items);
    await Promise.all([old, concurrent]);
    expect((await store.loadItems('tenant_status'))[0]?.label).toBe('现有选项');
    expect(getDictItems).toHaveBeenCalledTimes(2);
  });

  it('树刷新时只接受最近一次结果', async () => {
    const store = useDictStore();
    let finish!: (rows: DictType[]) => void;
    vi.mocked(getDictTypeTree).mockReturnValueOnce(
      new Promise((resolve) => {
        finish = resolve;
      }),
    );
    const older = store.loadTypes(true);
    await store.loadTypes(true);
    finish([]);
    await older;
    expect(store.types).toEqual(types);
  });

  it('成功写入后读取失败单独报告，清除旧的类型列表', async () => {
    const store = useDictStore();
    await store.loadTypes();
    vi.mocked(getDictTypeTree).mockRejectedValueOnce(new Error('中断'));
    await expect(
      store.createItem({ typeCode: 'tenant_status', label: '测试', value: 'TEST', sortNo: 0 }),
    ).resolves.toBe('11');
    expect(store.typesFailed).toBe(true);
    expect(store.types).toEqual([]);
    await store.loadTypes();
    expect(store.typesFailed).toBe(false);
    expect(store.types).toEqual(types);
    expect(createDictItem).toHaveBeenCalledTimes(1);
  });

  it('calls real APIs and refreshes type counts after item changes', async () => {
    const store = useDictStore();
    await store.createItem({
      typeCode: 'tenant_status',
      label: '启用',
      value: 'ACTIVE',
      sortNo: 1,
    });
    expect(createDictItem).toHaveBeenCalledTimes(1);
    expect(getDictTypeTree).toHaveBeenCalledTimes(1);

    await store.changeStatus(['10'], 'DISABLED', 'tenant_status');
    expect(changeDictItemStatus).toHaveBeenCalledWith(['10'], 'DISABLED');
    await store.batchRemove(['10'], 'tenant_status');
    expect(batchDeleteDictItems).toHaveBeenCalledWith(['10']);
  });

  it('updates types and items through APIs', async () => {
    const store = useDictStore();
    await store.updateType({ id: '1', typeName: '新租户状态', status: 'ACTIVE' });
    await store.updateItem(
      { id: '10', label: '已启用', value: 'ACTIVE', sortNo: 2, status: 'ACTIVE' },
      'tenant_status',
    );
    expect(updateDictType).toHaveBeenCalledWith({
      id: '1',
      typeName: '新租户状态',
      status: 'ACTIVE',
    });
    expect(updateDictItem).toHaveBeenCalledWith({
      id: '10',
      label: '已启用',
      value: 'ACTIVE',
      sortNo: 2,
      status: 'ACTIVE',
    });
  });

  it('deletes through APIs instead of localStorage demo storage', async () => {
    const store = useDictStore();
    await store.removeType('1');
    await store.removeItem('10', 'tenant_status');
    expect(deleteDictType).toHaveBeenCalledWith('1');
    expect(deleteDictItem).toHaveBeenCalledWith('10');
    expect(window.localStorage.getItem('lucidx-dict-demo')).toBeNull();
  });
});
