import { isAxiosError } from 'axios';
import type { DictItem, DictType } from '@/types/system';

export type Editor =
  | { kind: 'type'; type?: DictType }
  | { kind: 'item'; type: DictType; item?: DictItem }
  | { kind: 'view'; type: DictType; item: DictItem };

export type Operation =
  | { kind: 'removeType'; type: DictType }
  | { kind: 'removeItem' | 'removeMany'; type: DictType; rows: DictItem[] }
  | { kind: 'status'; type: DictType; rows: DictItem[]; status: DictItem['status'] };

export interface Change {
  message: string;
  typeCode?: string;
  created?: { id: string; value: string };
}

export const statuses = [
  { value: 'ACTIVE', label: '启用' },
  { value: 'DISABLED', label: '停用' },
];

export function revision(row: DictType | DictItem) {
  if (!row.revision) throw new Error('未取得字典版本，请刷新后再操作。');
  return row.revision;
}

export function errorMessage(cause: unknown, fallback: string) {
  return cause instanceof Error && !isAxiosError(cause) && cause.message ? cause.message : fallback;
}

export function download(blob: Blob, name: string) {
  const url = URL.createObjectURL(blob);
  try {
    const link = document.createElement('a');
    link.href = url;
    link.download = name;
    link.click();
  } finally {
    URL.revokeObjectURL(url);
  }
}
