import { describe, expect, it, vi } from 'vitest';
import type { DictItem } from '@/types/system';
import { useDict } from './useDict';

const items: DictItem[] = [
  {
    id: '1',
    typeCode: 'status',
    label: '启用',
    value: 'ACTIVE',
    sortNo: 1,
    status: 'ACTIVE',
    systemFlag: false,
  },
];

describe('useDict', () => {
  it('maps dictionary items to select options', async () => {
    const loader = vi.fn().mockResolvedValue(items);
    const { options } = useDict(loader);

    await expect(options('status')).resolves.toEqual([{ label: '启用', value: 'ACTIVE' }]);
    expect(loader).toHaveBeenCalledWith('status', false);
  });

  it('forces a refresh through the injected loader', async () => {
    const loader = vi.fn().mockResolvedValue(items);
    const { refresh } = useDict(loader);

    await refresh('status');
    expect(loader).toHaveBeenCalledWith('status', true);
  });
});
