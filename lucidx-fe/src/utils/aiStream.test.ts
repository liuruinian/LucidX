import { describe, expect, it } from 'vitest';
import { parseAiSseEvents } from './aiStream';

describe('parseAiSseEvents', () => {
  it('parses multiline data and keeps event order for resume', () => {
    const events = parseAiSseEvents(
      'id: 1001\nevent: content.delta\ndata: {"delta":"a"}\ndata: {"delta":"b"}\n\n' +
        'id: 1002\nevent: done\ndata: {"status":"completed"}\n\n',
    );

    expect(events).toEqual([
      { id: '1001', event: 'content.delta', data: '{"delta":"a"}\n{"delta":"b"}' },
      { id: '1002', event: 'done', data: '{"status":"completed"}' },
    ]);
  });
});
