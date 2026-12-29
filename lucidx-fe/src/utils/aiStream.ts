export interface AiSseEvent {
  id: string;
  event: string;
  data: string;
}

export function parseAiSseEvents(input: string): AiSseEvent[] {
  const events: AiSseEvent[] = [];
  let id = '';
  let event = 'message';
  let data: string[] = [];
  const flush = () => {
    if (data.length > 0) {
      events.push({ id, event, data: data.join('\n') });
    }
    id = '';
    event = 'message';
    data = [];
  };

  for (const line of input.replaceAll('\r\n', '\n').split('\n')) {
    if (line === '') {
      flush();
      continue;
    }
    if (line.startsWith(':')) continue;
    const separator = line.indexOf(':');
    const field = separator < 0 ? line : line.slice(0, separator);
    const value = separator < 0 ? '' : line.slice(separator + 1).replace(/^ /, '');
    if (field === 'id') id = value;
    if (field === 'event') event = value || 'message';
    if (field === 'data') data.push(value);
  }
  flush();
  return events;
}

export function lastAiEventId(events: readonly AiSseEvent[]): string | undefined {
  return events.at(-1)?.id || undefined;
}

export async function* readAiStream(response: Response): AsyncGenerator<AiSseEvent> {
  if (!response.ok || !response.body) {
    throw new Error(`AI 流式请求失败（${response.status}）`);
  }
  const reader = response.body.getReader();
  const decoder = new TextDecoder();
  let pending = '';
  try {
    while (true) {
      const result = await reader.read();
      pending += decoder.decode(result.value, { stream: !result.done });
      const boundary = pending.lastIndexOf('\n\n');
      if (boundary >= 0) {
        for (const event of parseAiSseEvents(pending.slice(0, boundary + 2))) yield event;
        pending = pending.slice(boundary + 2);
      }
      if (result.done) {
        for (const event of parseAiSseEvents(pending)) yield event;
        break;
      }
    }
  } finally {
    reader.releaseLock();
  }
}
