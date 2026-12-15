export interface ApiKeySignInput {
  appKey: string;
  secret: string;
  method: string;
  path: string;
  date?: string;
}

export interface ApiKeySignedHeaders {
  Date: string;
  Authorization: string;
  curl: string;
}

function toBase64(buffer: ArrayBuffer): string {
  const bytes = new Uint8Array(buffer);
  let binary = '';
  for (const byte of bytes) binary += String.fromCharCode(byte);
  return btoa(binary);
}

/**
 * 按 APISIX hmac-auth（draft-cavage-http-signatures）生成签名头。
 * signing string: keyId \n METHOD request-target \n date: <GMT> \n
 */
export async function createApisixHmacHeaders(
  input: ApiKeySignInput,
): Promise<ApiKeySignedHeaders> {
  const method = input.method.trim().toUpperCase();
  const path = input.path.trim();
  const date = input.date ?? new Date().toUTCString();
  const signingString = `${input.appKey}\n${method} ${path}\ndate: ${date}\n`;

  const encoder = new TextEncoder();
  const cryptoKey = await crypto.subtle.importKey(
    'raw',
    encoder.encode(input.secret),
    { name: 'HMAC', hash: 'SHA-256' },
    false,
    ['sign'],
  );
  const signatureBuffer = await crypto.subtle.sign(
    'HMAC',
    cryptoKey,
    encoder.encode(signingString),
  );
  const signature = toBase64(signatureBuffer);
  const authorization =
    `Signature keyId="${input.appKey}",algorithm="hmac-sha256",` +
    `headers="@request-target date",signature="${signature}"`;

  const curl =
    `curl -i -X ${method} "http://localhost:9080${path}" \\\n` +
    `  -H "Date: ${date}" \\\n` +
    `  -H 'Authorization: ${authorization}'`;

  return { Date: date, Authorization: authorization, curl };
}
