// lucidx-codegen:v1 system:asset
import type { Asset, AssetInput } from '@/types/asset';

// 编辑时只复制普通字段，受保护字段由用户显式填写。
export function draft(row?: Asset): AssetInput {
  return {
    code: row?.code ?? '',
    name: row?.name ?? '',
    quantity: row?.quantity ?? 0,
    enabled: row?.enabled ?? true,
  };
}

function isInteger(value: number): boolean {
  return Number.isInteger(value) && value >= -2147483648 && value <= 2147483647;
}

export function validate(input: AssetInput): string {
  if (!input.code.trim() || input.code.length > 64) {
    return '请输入 64 个字符以内的资产编号';
  }
  if (!input.name.trim() || input.name.length > 128) {
    return '请输入 128 个字符以内的资产名称';
  }
  if (!isInteger(input.quantity)) {
    return '数量必须是 32 位整数';
  }
  if (input.email && input.email.length > 160) {
    return '联系邮箱不能超过 160 个字符';
  }
  return '';
}
