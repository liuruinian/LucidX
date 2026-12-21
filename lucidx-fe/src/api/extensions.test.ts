import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';

import {
  approveTask,
  connectIntegration,
  downloadReport,
  evaluateRule,
  loadDiagram,
  previewReport,
  publishWorkflow,
  recordEntry,
  revokeIntegration,
  trialRule,
} from './extensions';
import { configureHttp, http, resetHttpStateForTests } from './http';

describe('optional modules over the authenticated BFF', () => {
  const original = http.defaults.adapter;
  const id = '9007199254740993';
  const calls: string[] = [];

  beforeEach(() => {
    calls.length = 0;
    configureHttp({
      getCsrfToken: () => 'extension-csrf',
      reloadSession: vi.fn(async () => undefined),
      refresh: vi.fn(),
      clearSession: vi.fn(),
    });
    http.defaults.adapter = async (config) => {
      calls.push(`${config.method} ${config.url}`);
      if (config.method !== 'get') {
        expect(config.headers.get('X-CSRF-Token')).toBe('extension-csrf');
        expect(config.headers.has('Authorization')).toBe(false);
      }
      const pdf = config.params?.format === 'PDF';
      const type = pdf ? 'application/pdf' : 'text/html';
      const payload =
        config.responseType === 'blob'
          ? new Blob(['body'], { type })
          : {
              code: 0,
              msg: '',
              data: config.method === 'get' ? config.params : JSON.parse(config.data ?? '{}'),
            };
      return {
        status: 200,
        statusText: 'OK',
        headers: { 'content-type': type },
        config,
        data: payload,
      };
    };
  });

  afterEach(() => {
    http.defaults.adapter = original;
    resetHttpStateForTests();
  });

  it('keeps reviewer identity and rejects unsafe task and process identifiers', async () => {
    const design = { name: '差旅', steps: [{ name: '主管', reviewerId: id }] };

    expect(await publishWorkflow(design)).toEqual(design);
    expect(await approveTask('task-3', false)).toEqual({ approve: false });
    await expect(loadDiagram('0')).rejects.toThrow('主键');
    await expect(approveTask('../x', true)).rejects.toThrow('任务');
    expect(calls).toEqual(['post /system/workflow', 'post /system/workflow/tasks/task-3']);
  });

  it('keeps preview and download filters aligned and rejects a non-document response', async () => {
    const period = { from: '2026-02-01', to: '2026-02-28' };
    const entry = {
      category: '月报',
      bookedOn: period.from,
      reference: 'FY-01',
      amount: '123456789123.45',
    };

    expect(await recordEntry(entry)).toEqual(entry);
    expect(await previewReport(id, period)).toEqual(period);
    const file = await downloadReport(id, 'PDF', period);
    await expect(downloadReport(id, 'XLSX', period)).rejects.toThrow('下载响应');
    await expect(downloadReport('../x', 'PDF', period)).rejects.toThrow('主键');

    expect(file.type).toBe('application/pdf');
    expect(calls).toHaveLength(4);
  });

  it('posts bounded DSL inputs as decimal strings without placing them in the URL', async () => {
    const inputs = { amount: '121.01', quantity: '0', score: '0' };
    const source = 'start RETURN 通过';

    expect(await trialRule(source, inputs)).toEqual({ source, inputs });
    expect(await evaluateRule(id, inputs)).toEqual({ inputs });
    await expect(evaluateRule('1?', inputs)).rejects.toThrow('主键');
    expect(calls).toEqual(['post /system/rule/trial', `post /system/rule/${id}/evaluate`]);
  });

  it('allows only the binding id and receipt channel with its public label', async () => {
    const binding = { keyId: id, label: '检索', channel: 'IN_APP' as const };

    expect(await connectIntegration(binding)).toEqual(binding);
    await revokeIntegration(id);
    await expect(revokeIntegration('../x')).rejects.toThrow('主键');

    expect(calls).toEqual(['post /system/integration', `delete /system/integration/${id}`]);
  });
});
