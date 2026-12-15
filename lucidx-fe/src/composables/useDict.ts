import type { DictItem } from '@/types/system';

export interface DictOption {
  label: string;
  value: string;
}

export type DictLoader = (typeCode: string, force?: boolean) => Promise<DictItem[]>;

/**
 * 字典选项 composable：加载函数由调用方注入，缓存与失效由 dict store 负责。
 * 这样 composables 不需要反向依赖 api/stores。
 */
export function useDict(loadItems: DictLoader) {
  async function options(typeCode: string, force = false): Promise<DictOption[]> {
    const items = await loadItems(typeCode, force);
    return items.map((item) => ({ label: item.label, value: item.value }));
  }

  async function refresh(typeCode: string) {
    return options(typeCode, true);
  }

  return { options, refresh };
}
