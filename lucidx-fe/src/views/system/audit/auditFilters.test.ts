import { describe, expect, it } from 'vitest';
import { EMPTY_AUDIT_FILTERS, buildAuditFilterParams, formatAuditTime } from './auditFilters';

describe('auditFilters', () => {
  it('builds trimmed filter params and converts local times to instants', () => {
    const params = buildAuditFilterParams({
      ...EMPTY_AUDIT_FILTERS,
      tenantId: ' 8 ',
      operation: ' system:user:create ',
      source: 'SYSTEM',
      outcome: 'FAILURE',
      from: '2026-12-18T09:30',
      to: '2026-12-18T10:45',
    });

    expect(params).toEqual({
      tenantId: 8,
      operation: 'system:user:create',
      source: 'SYSTEM',
      outcome: 'FAILURE',
      from: new Date('2026-12-18T09:30').toISOString(),
      to: new Date('2026-12-18T10:45').toISOString(),
    });
  });

  it('preserves a 64-bit tenant id without truncation', () => {
    const tenantId = '260689603802062849';
    expect(buildAuditFilterParams({ ...EMPTY_AUDIT_FILTERS, tenantId })).toEqual({ tenantId });
    expect(() =>
      buildAuditFilterParams({ ...EMPTY_AUDIT_FILTERS, tenantId: '9223372036854775808' }),
    ).toThrow('租户 ID');
  });

  it('omits empty filters', () => {
    expect(buildAuditFilterParams(EMPTY_AUDIT_FILTERS)).toEqual({});
  });

  it('rejects invalid tenant and operation values', () => {
    expect(() => buildAuditFilterParams({ ...EMPTY_AUDIT_FILTERS, tenantId: '0' })).toThrow(
      '租户 ID 必须是正整数',
    );
    expect(() => buildAuditFilterParams({ ...EMPTY_AUDIT_FILTERS, tenantId: '1 or 1=1' })).toThrow(
      '租户 ID 必须是正整数',
    );
    expect(() =>
      buildAuditFilterParams({ ...EMPTY_AUDIT_FILTERS, operation: 'system user' }),
    ).toThrow('操作标识');
  });

  it('rejects reversed time ranges', () => {
    expect(() =>
      buildAuditFilterParams({
        ...EMPTY_AUDIT_FILTERS,
        from: '2026-12-18T11:00',
        to: '2026-12-18T10:00',
      }),
    ).toThrow('开始时间不能晚于结束时间');
  });

  it('formats invalid times without throwing', () => {
    expect(formatAuditTime(null)).toBe('—');
    expect(formatAuditTime('not-a-date')).toBe('not-a-date');
    expect(formatAuditTime('2026-12-18T10:00:00Z')).not.toBe('—');
  });
});
