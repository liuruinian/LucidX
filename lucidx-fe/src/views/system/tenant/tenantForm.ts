import { isAxiosError } from 'axios';
import type { Tenant } from '@/types/system';

const BUSINESS_OFFSET = 8 * 60 * 60 * 1000;

export function tenantKind(tenant: Pick<Tenant, 'tenantCode' | 'tenantType'>) {
  return tenant.tenantType === 'PLATFORM' || tenant.tenantCode === 'platform'
    ? 'PLATFORM'
    : 'ENTERPRISE';
}

export function expiryDate(raw?: string | null) {
  if (!raw) return '';
  const time = Date.parse(raw);
  if (!Number.isFinite(time)) throw new Error('过期时间格式异常，请重新核对。');
  return new Date(time + BUSINESS_OFFSET).toISOString().slice(0, 10);
}

export function expiryValue(value: string, previous?: string | null) {
  if (!value) return null;
  if (previous && expiryDate(previous) === value) return previous;
  const output = value + 'T23:59:59+08:00';
  if (
    !/^\d{4}-\d{2}-\d{2}$/.test(value) ||
    value.startsWith('0000') ||
    expiryDate(output) !== value
  )
    throw new Error('过期时间无效，请填写完整日期。');
  return output;
}

export function expired(value?: string | null, now = Date.now()) {
  return !!value && Date.parse(value) <= now;
}

export function codeError(code: string) {
  if (code === 'platform') return '平台保留编码不能用于企业租户。';
  if (!/^[a-z][a-z0-9_-]{1,63}$/.test(code))
    return '租户编码为 2 至 64 位，以小写字母开头，可含小写字母、数字、下划线和短横线。';
  return '';
}

export function domainError(domain: string) {
  if (!domain) return '';
  return domain.length > 128 ||
    domain.split('.').some((label) => !/^[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?$/i.test(label))
    ? '请输入有效的绑定域名，最多 128 个字符，不含协议、路径和端口。'
    : '';
}

export function quotaError(value: string, used: number, previous?: number | null) {
  if (!value) return '';
  if (!/^[1-9]\d{0,9}$/.test(value) || Number(value) > 2147483647)
    return '账号额度应为 1 至 2147483647 的整数，留空表示不限。';
  if (Number(value) < used && Number(value) !== previous)
    return `账号额度不能低于已使用的 ${used} 个名额，停用账号也计入用量。`;
  return '';
}

export function tenantError(cause: unknown, fallback: string) {
  return cause instanceof Error && !isAxiosError(cause) && cause.message ? cause.message : fallback;
}
