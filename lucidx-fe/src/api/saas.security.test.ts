import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { configureHttp, http, resetHttpStateForTests } from './http';
import {
  deleteFile,
  downloadFile,
  exportAssets,
  importAssets,
  markMessageRead,
  provisionTenant,
  uploadFile,
} from './saas';

describe('SaaS API security contracts', () => {
  const originalAdapter = http.defaults.adapter;

  beforeEach(() => {
    configureHttp({
      getCsrfToken: () => 'session-csrf',
      reloadSession: vi.fn(async () => undefined),
      refresh: vi.fn(),
      clearSession: vi.fn(),
    });
  });

  afterEach(() => {
    http.defaults.adapter = originalAdapter;
    resetHttpStateForTests();
  });

  it('uploads form data through the ordinary CSRF interceptor', async () => {
    const calls: string[] = [];
    const file = new File(['a'], 'assets.csv', { type: 'text/csv' });
    http.defaults.adapter = async (config) => {
      calls.push(config.url ?? '');
      expect(config.headers.get('X-CSRF-Token')).toBe('session-csrf');
      expect(config.data).toBeInstanceOf(FormData);
      expect(config.data.get('file').name).toBe('assets.csv');
      if (config.url === '/system/asset/import') {
        expect(config.params.format).toBe('CSV');
      }
      return {
        data: { code: 0, msg: '', data: { inserted: 1, errors: [] } },
        status: 200,
        statusText: 'OK',
        headers: {},
        config,
      };
    };

    await uploadFile(file);
    const report = await importAssets(file);

    expect(calls).toEqual(['/system/file', '/system/asset/import']);
    expect(report.inserted).toBe(1);
  });

  it('keeps 64-bit ids and sends one idempotency header without URL credentials', async () => {
    const key = crypto.randomUUID();
    const id = '9007199254740993';
    http.defaults.adapter = async (config) => {
      expect(config.url).toBe('/system/tenant/provision');
      expect(config.headers.get('Idempotency-Key')).toBe(key);
      expect(config.headers.get('X-CSRF-Token')).toBe('session-csrf');
      expect(JSON.parse(config.data).packageId).toBe(id);
      return {
        data: { code: 0, msg: '', data: { tenantId: id } },
        status: 200,
        statusText: 'OK',
        headers: {},
        config,
      };
    };

    const result = await provisionTenant(
      {
        tenantCode: 'example',
        tenantName: '示例租户',
        organizationName: '总部',
        username: 'admin',
        password: crypto.randomUUID(),
        packageId: id,
      },
      key,
    );

    expect(result.tenantId).toBe(id);
  });

  it('only accepts attachments of the requested type and rejects path fragments', async () => {
    const calls: string[] = [];
    http.defaults.adapter = async (config) => {
      calls.push(config.url ?? '');
      expect(config.responseType).toBe('blob');
      const type = config.params?.format === 'XLSX' ? 'text/html' : 'application/octet-stream';
      return {
        data: new Blob(['test'], { type }),
        status: 200,
        statusText: 'OK',
        headers: { 'content-type': type },
        config,
      };
    };

    const file = await downloadFile('9007199254740993');
    await expect(exportAssets('XLSX')).rejects.toThrow('下载响应无效');
    await expect(downloadFile('../admin')).rejects.toThrow('主键');
    await expect(deleteFile('0')).rejects.toThrow('主键');
    await expect(markMessageRead('1?')).rejects.toThrow('主键');
    await expect(importAssets(new File(['bad'], 'bad.xls'))).rejects.toThrow('CSV');

    expect(file.size).toBe(4);
    expect(calls).toEqual(['/system/file/9007199254740993/download', '/system/asset/export']);
  });
});
