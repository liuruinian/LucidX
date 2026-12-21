import { webcrypto } from 'node:crypto';
import { createHmac } from 'node:crypto';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { createApisixHmacHeaders } from './useApiKeySign';

describe('createApisixHmacHeaders', () => {
  beforeEach(() => {
    vi.stubGlobal('crypto', webcrypto);
  });

  it('generates an APISIX hmac-sha256 signature header', async () => {
    const date = 'Tue, 15 Dec 2026 10:00:00 GMT';
    const appKey = 'ak_demo';
    const secret = crypto.randomUUID();
    const headers = await createApisixHmacHeaders({
      appKey,
      secret,
      method: 'GET',
      path: '/demo/ping',
      date,
    });

    const signingString = `${appKey}\nGET /demo/ping\ndate: ${date}\n`;
    const expected = createHmac('sha256', secret).update(signingString).digest('base64');

    expect(headers.Date).toBe(date);
    expect(headers.Authorization).toBe(
      `Signature keyId="${appKey}",algorithm="hmac-sha256",headers="@request-target date",signature="${expected}"`,
    );
    expect(headers.curl).toContain('http://localhost:9080/demo/ping');
    expect(headers.curl).toContain(headers.Authorization);
  });
});
