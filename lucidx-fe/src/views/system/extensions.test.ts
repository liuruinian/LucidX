import { describe, expect, it, vi } from 'vitest';

import { describeGraph, parseGraph } from './rule/graph';
import { moveItem, useExtensionAction } from './useExtensionAction';

describe('optional module editors', () => {
  it('edits node targets and round-trips a typed DSL without evaluating it', () => {
    const source = [
      'start IF amount >= 1000.02 THEN check ELSE pass',
      'check IF quantity != 0 THEN hold ELSE pass',
      'hold RETURN 复核',
      'pass RETURN 放行',
    ].join('\n');

    const graph = parseGraph(source);

    expect(describeGraph(graph)).toBe(source);
    expect(graph[0]).toMatchObject({ value: '1000.02', field: 'amount', yes: 'check', no: 'pass' });
    expect(graph[2]).toMatchObject({ id: 'hold', kind: 'RETURN', result: '复核' });
    graph[0]!.value = '-0.01';
    expect(describeGraph(graph)).toContain('amount >= -0.01');
  });

  it.each([
    'start RUN sql',
    'start RETURN ok\nstart RETURN bad',
    'not_start RETURN 错误',
    'start IF unsupported < 1 THEN a ELSE b',
    'start RETURN <script>',
    'start IF amount >= 1 THEN start ELSE start',
    'start IF amount >= 1 THEN absent ELSE end\nend RETURN ok',
    'start RETURN ok\nunreachable RETURN 失联',
    'start RETURN ' + 'a'.repeat(4096),
  ])('rejects unsafe or invalid rule %s', (source) => {
    expect(() => parseGraph(source)).toThrow();
  });

  it('moves only within an existing sequence and retains the original item', () => {
    const steps = [{ name: '一' }, { name: '二' }, { name: '三' }];
    const first = steps[0];
    moveItem(steps, 0, -1);
    moveItem(steps, 2, 1);
    expect(steps[0]).toBe(first);

    moveItem(steps, 0, 1);

    expect(steps.map((step) => step.name)).toEqual(['二', '一', '三']);
    expect(steps[1]).toBe(first);
  });

  it('prevents duplicate submissions, surfaces a failed action and allows a retry', async () => {
    const { busy, error, run } = useExtensionAction();
    const operation = vi
      .fn()
      .mockRejectedValueOnce(new Error('审批失败'))
      .mockResolvedValue(undefined);

    const first = run(operation);
    expect(busy.value).toBe(true);
    await run(operation);
    await first;

    expect(operation).toHaveBeenCalledOnce();
    expect(error.value).toBe('审批失败');
    expect(busy.value).toBe(false);
    await run(operation);
    expect(error.value).toBe('');
    expect(operation).toHaveBeenCalledTimes(2);
  });
});
