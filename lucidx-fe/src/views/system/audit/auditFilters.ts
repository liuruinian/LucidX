import type { AuditSource, AuditFilterParams } from '@/types/audit';

export interface AuditFilterForm {
  tenantId: string;
  operation: string;
  source: string;
  outcome: string;
  from: string;
  to: string;
}

export type { AuditFilterParams };

export const EMPTY_AUDIT_FILTERS: AuditFilterForm = {
  tenantId: '',
  operation: '',
  source: '',
  outcome: '',
  from: '',
  to: '',
};

function toInstant(value: string, label: string) {
  const date = new Date(value);
  if (Number.isNaN(date.getTime())) {
    throw new Error(`${label}格式无效，请重新选择`);
  }
  return date.toISOString();
}

export function buildAuditFilterParams(form: AuditFilterForm): AuditFilterParams {
  const params: AuditFilterParams = {};
  const tenantId = form.tenantId.trim();
  if (tenantId) {
    if (!/^[1-9]\d{0,18}$/.test(tenantId) || BigInt(tenantId) > 9223372036854775807n) {
      throw new Error('租户 ID 必须是正整数');
    }
    const numeric = Number(tenantId);
    params.tenantId = Number.isSafeInteger(numeric) ? numeric : tenantId;
  }
  const operation = form.operation.trim();
  if (operation) {
    if (!/^[a-zA-Z0-9._:-]{1,128}$/.test(operation)) {
      throw new Error('操作标识只能包含字母、数字及 . _ : -');
    }
    params.operation = operation;
  }
  if (form.source) {
    params.source = form.source as AuditSource;
  }
  if (form.outcome) {
    params.outcome = form.outcome as AuditFilterParams['outcome'];
  }
  const from = form.from ? toInstant(form.from, '开始时间') : '';
  const to = form.to ? toInstant(form.to, '结束时间') : '';
  if (from && to && new Date(from).getTime() > new Date(to).getTime()) {
    throw new Error('开始时间不能晚于结束时间');
  }
  if (from) {
    params.from = from;
  }
  if (to) {
    params.to = to;
  }
  return params;
}

export function formatAuditTime(value: string | null | undefined) {
  if (!value) {
    return '—';
  }
  const date = new Date(value);
  if (Number.isNaN(date.getTime())) {
    return value;
  }
  return new Intl.DateTimeFormat('zh-CN', {
    year: 'numeric',
    month: '2-digit',
    day: '2-digit',
    hour: '2-digit',
    minute: '2-digit',
    second: '2-digit',
    hour12: false,
  }).format(date);
}
