import { describe, expect, it } from 'vitest';
import {
  expiryDate,
  expiryValue,
  quotaError,
  domainError,
  expired,
  tenantKind,
  codeError,
} from './tenantForm';

describe('租户资料规则', () => {
  it('按东八区进行日期回显，未更改时完整保留原始精度', () => {
    const raw = '2031-01-31T16:01:02.456789Z';
    expect(expiryDate(raw)).toBe('2031-02-01');
    expect(expiryValue('2031-02-01', raw)).toBe(raw);
    expect(expiryValue('2031-02-03', raw)).toBe('2031-02-03T23:59:59+08:00');
    expect(expiryValue('', raw)).toBeNull();
    expect(expiryDate(null)).toBe('');
    expect(() => expiryValue('2031-02-29')).toThrow();
    expect(() => expiryDate('invalid')).toThrow();
  });
  it('到期按精确时刻判断，空表示长期有效', () => {
    const now = Date.parse('2032-01-01T00:00:00+08:00');
    expect(expired('2031-12-31T16:00:00Z', now)).toBe(true);
    expect(expired('2031-12-31T16:00:01Z', now)).toBe(false);
    expect(expired(null, now)).toBe(false);
  });
  it('接受整数额度及不限，同时保护存量已超额租户的其他资料修改', () => {
    expect(quotaError('', 10)).toBe('');
    expect(quotaError('2147483647', 1)).toBe('');
    expect(quotaError('2', 3, 2)).toBe('');
    for (const value of ['0', '1.2', '3e4', '-1', '2147483648', '1'])
      expect(quotaError(value, 2)).toContain('额度');
  });
  it('保护平台保留标识，拒绝非法域名，允许多段合法域名', () => {
    expect(codeError('platform')).toContain('平台');
    expect(codeError('acme-1_x')).toBe('');
    expect(codeError('A')).toContain('编码');
    expect(tenantKind({ tenantType: 'ENTERPRISE', tenantCode: 'platform' })).toBe('PLATFORM');
    expect(domainError('a-1.Example.org')).toBe('');
    for (const domain of ['a..b', 'a-.b', 'x.-c', 'a.', 'https://a.b', 'a'.repeat(64) + '.com'])
      expect(domainError(domain)).toContain('域名');
  });
});
